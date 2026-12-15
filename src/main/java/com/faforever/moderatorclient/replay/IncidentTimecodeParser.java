package com.faforever.moderatorclient.replay;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a game time out of the free-text incident timecode reporters type, such as "18:00", "1:05:30",
 * "18 min", "18m30s" or a bare "18". The earliest time in the text wins.
 */
public final class IncidentTimecodeParser {
    /** Longer than any real game; anything beyond is a typo or a wall-clock date, not a game time. */
    static final int MAX_SECONDS = 6 * 3600;

    private static final Pattern COLON = Pattern.compile("(?<!\\d)(\\d{1,3}):(\\d{1,2})(?::(\\d{1,2}))?(?!\\d)");
    private static final Pattern DOT = Pattern.compile("(?<![\\d.])(\\d{1,3})\\.(\\d{2})(?![\\d.])");
    private static final Pattern UNIT = Pattern.compile(
            "(\\d{1,3})\\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)(?![a-z])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern SEPARATED = Pattern.compile(
            "\\s*(\\d{1,3})[\\s\\-,;_/]+(\\d{1,2})(?:[\\s\\-,;_/]+(\\d{1,2}))?\\s*");

    private IncidentTimecodeParser() {
    }

    public record Timecode(int seconds, String matchedText) {
    }

    private record Candidate(int start, Timecode timecode) {
    }

    /**
     * The game time in {@code text}, or empty when there is none. "0:00" counts as none: reporters type it as a
     * placeholder, and a pause at the very start would show nothing.
     */
    public static Optional<Timecode> parse(String text) {
        return parseAny(text).filter(timecode -> timecode.seconds() > 0);
    }

    private static Optional<Timecode> parseAny(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        List<Candidate> candidates = new ArrayList<>();
        findColon(text).ifPresent(candidates::add);
        findDot(text).ifPresent(candidates::add);
        findUnits(text).ifPresent(candidates::add);
        Optional<Timecode> earliest = candidates.stream()
                .min(Comparator.comparingInt(Candidate::start))
                .map(Candidate::timecode);
        if (earliest.isPresent()) {
            return earliest;
        }
        Optional<Timecode> separated = findSeparatedClock(text);
        return separated.isPresent() ? separated : findBareMinutes(text);
    }

    /**
     * "17 26", "17-26" or "1 17 26": a clock time typed without colons. Only when the text is nothing but those
     * two or three numbers, so counts and ids elsewhere in a sentence are never read as a time.
     */
    private static Optional<Timecode> findSeparatedClock(String text) {
        Matcher matcher = SEPARATED.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        int first = Integer.parseInt(matcher.group(1));
        int second = Integer.parseInt(matcher.group(2));
        if (second >= 60) {
            return Optional.empty();
        }
        int seconds;
        if (matcher.group(3) != null) {
            int third = Integer.parseInt(matcher.group(3));
            if (third >= 60) {
                return Optional.empty();
            }
            seconds = first * 3600 + second * 60 + third;
        } else {
            seconds = first * 60 + second;
        }
        return seconds <= MAX_SECONDS ? Optional.of(new Timecode(seconds, text.trim())) : Optional.empty();
    }

    private static Optional<Candidate> findColon(String text) {
        Matcher matcher = COLON.matcher(text);
        while (matcher.find()) {
            int first = Integer.parseInt(matcher.group(1));
            int second = Integer.parseInt(matcher.group(2));
            Integer seconds;
            if (matcher.group(3) != null) {
                int third = Integer.parseInt(matcher.group(3));
                seconds = second < 60 && third < 60 ? first * 3600 + second * 60 + third : null;
            } else {
                seconds = second < 60 ? first * 60 + second : null;
            }
            // "0:00" is a placeholder: skip it so a real time later in the text still counts
            if (seconds != null && seconds > 0 && seconds <= MAX_SECONDS) {
                return Optional.of(new Candidate(matcher.start(), new Timecode(seconds, matcher.group())));
            }
        }
        return Optional.empty();
    }

    private static Optional<Candidate> findDot(String text) {
        Matcher matcher = DOT.matcher(text);
        while (matcher.find()) {
            int minutes = Integer.parseInt(matcher.group(1));
            int seconds = Integer.parseInt(matcher.group(2));
            if (seconds < 60 && minutes * 60 + seconds > 0 && minutes * 60 + seconds <= MAX_SECONDS) {
                return Optional.of(new Candidate(matcher.start(), new Timecode(minutes * 60 + seconds, matcher.group())));
            }
        }
        return Optional.empty();
    }

    /** Sums one run of falling units ("1h 5m 30s"); a repeated or larger unit starts a second time and ends the run. */
    private static Optional<Candidate> findUnits(String text) {
        Matcher matcher = UNIT.matcher(text);
        int start = -1;
        int end = -1;
        int total = 0;
        int lastUnitSeconds = Integer.MAX_VALUE;
        while (matcher.find()) {
            int unitSeconds = unitSeconds(matcher.group(2));
            boolean adjacent = start < 0 || text.substring(end, matcher.start()).matches("[\\s,]*(and\\s*)?");
            if (unitSeconds >= lastUnitSeconds || !adjacent) {
                break;
            }
            if (start < 0) {
                start = matcher.start();
            }
            total += Integer.parseInt(matcher.group(1)) * unitSeconds;
            end = matcher.end();
            lastUnitSeconds = unitSeconds;
        }
        if (start < 0 || total == 0 || total > MAX_SECONDS) {
            return Optional.empty();
        }
        return Optional.of(new Candidate(start, new Timecode(total, text.substring(start, end))));
    }

    private static int unitSeconds(String unit) {
        String lower = unit.toLowerCase(Locale.ROOT);
        if (lower.startsWith("h")) {
            return 3600;
        }
        return lower.startsWith("m") ? 60 : 1;
    }

    /** "18" or "around 18" means minutes, but only when it is the one number in the text. */
    private static Optional<Timecode> findBareMinutes(String text) {
        Matcher matcher = NUMBER.matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        String number = matcher.group();
        if (matcher.find() || number.length() > 3) {
            return Optional.empty();
        }
        int minutes = Integer.parseInt(number);
        return minutes * 60 <= MAX_SECONDS ? Optional.of(new Timecode(minutes * 60, number)) : Optional.empty();
    }
}
