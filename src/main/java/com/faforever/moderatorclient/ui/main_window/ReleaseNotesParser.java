package com.faforever.moderatorclient.ui.main_window;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a GitHub release body (PR summary, CodeRabbit summary or free-form notes) into named areas with
 * their change items, so the changelog tab can show one row per area.
 */
final class ReleaseNotesParser {

    static final String DEFAULT_AREA = "Changes";

    private static final String CODERABBIT_MARKER = "<!-- This is an auto-generated comment: release notes by coderabbit.ai -->";
    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern MARKDOWN_HEADING = Pattern.compile("^#{1,6}\\s+(.+?)\\s*#*$");
    private static final Pattern BOLD_LINE = Pattern.compile("^\\*\\*(.+?)\\*\\*:?$");
    private static final Pattern BULLET = Pattern.compile("^(?:[-*+]|\\d+[.)])\\s+(?:\\[[ xX]]\\s+)?(.*)$");
    private static final Pattern BOLD_GROUP = Pattern.compile("^\\*\\*([^*]+?):?\\*\\*:?$");
    private static final Pattern BOLD_PREFIX = Pattern.compile("^\\*\\*([^*]+?)\\*\\*\\s*(?::|–|—|-)\\s*(.+)$");
    private static final Pattern BOLD_PREFIX_COLON_INSIDE = Pattern.compile("^\\*\\*([^*]+?):\\*\\*\\s*(.+)$");
    private static final Pattern RELEASED_FROM = Pattern.compile("^Released from\\s+(https?://\\S+)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern GENERIC_HEADING = Pattern.compile(
            "(?i)^(summary|changelog|change log|changes|release notes|what's changed|whats changed|summary by coderabbit)$");
    private static final Pattern SKIPPED_HEADING = Pattern.compile("(?i)^(test plan|testing|checklist|how to test)$");
    private static final int MAX_PLAIN_HEADING_LENGTH = 40;

    private ReleaseNotesParser() {
    }

    /**
     * The kind of change, from the release-note format used since the changelog shows them: a bullet starting
     * with "New:", "Improved:", "Fixed:" or "Removed:" (also "[New]" or "**New:**"), or a section heading
     * with one of those names. Older notes have none, and their items stay untagged.
     */
    enum Kind {
        NEW("New"), IMPROVED("Improved"), FIXED("Fixed"), REMOVED("Removed");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }

        String cssClass() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Also accepts the Keep a Changelog names "Added" and "Changed". */
        static Kind of(String word) {
            return switch (word.strip().toLowerCase(Locale.ROOT)) {
                case "new", "added" -> NEW;
                case "improved", "changed" -> IMPROVED;
                case "fixed" -> FIXED;
                case "removed" -> REMOVED;
                default -> null;
            };
        }
    }

    private static final String KIND_WORDS = "new|added|improved|changed|fixed|removed";
    private static final Pattern KIND_PREFIX = Pattern.compile(
            "(?i)^(?:\\[(" + KIND_WORDS + ")]\\s*:?|\\*\\*(" + KIND_WORDS + "):?\\*\\*\\s*:?|(" + KIND_WORDS + "):)\\s*(.+)$");
    private static final Pattern KIND_HEADING = Pattern.compile("(?i)^(" + KIND_WORDS + ")$");

    static final class Item {
        private String text;
        private final Kind kind;
        private final List<String> details = new ArrayList<>();

        Item(String text) {
            this(text, null);
        }

        Item(String text, Kind kind) {
            this.text = text;
            this.kind = kind;
        }

        String text() {
            return text;
        }

        /** Null for an untagged item. */
        Kind kind() {
            return kind;
        }

        List<String> details() {
            return details;
        }
    }

    record Area(String name, List<Item> items) {
    }

    record ReleaseNotes(List<Area> areas, String sourceUrl) {
        int changeCount() {
            return areas.stream().mapToInt(area -> area.items().size()).sum();
        }

        int count(Kind kind) {
            return (int) areas.stream().flatMap(area -> area.items().stream()).filter(item -> item.kind() == kind).count();
        }

        /** Whether these notes use the tagged format at all; older releases do not. */
        boolean hasKinds() {
            return areas.stream().flatMap(area -> area.items().stream()).anyMatch(item -> item.kind() != null);
        }
    }

    static ReleaseNotes parse(String body) {
        String text = body == null ? "" : body.replace("\t", "    ");
        // The release workflow appends "Released from <PR>" after any CodeRabbit block, so read it before trimming.
        String sourceUrl = text.lines()
                .map(line -> RELEASED_FROM.matcher(line.strip()))
                .filter(Matcher::matches)
                .map(matcher -> matcher.group(1))
                .reduce((first, second) -> second)
                .orElse(null);
        int coderabbitStart = text.indexOf(CODERABBIT_MARKER);
        if (coderabbitStart > 0 && containsBullet(HTML_COMMENT.matcher(text.substring(0, coderabbitStart)).replaceAll(""))) {
            text = text.substring(0, coderabbitStart);
        }
        text = HTML_COMMENT.matcher(text).replaceAll("");

        String[] lines = text.split("\\R", -1);
        Map<String, Area> areas = new LinkedHashMap<>();

        String sectionArea = null;
        Kind sectionKind = null;
        int sectionKindLevel = 0;
        boolean skipping = false;
        String groupArea = null;
        int groupIndent = -1;
        Item lastItem = null;
        int lastItemIndent = -1;
        boolean lastLineWasBullet = false;

        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                lastLineWasBullet = false;
                continue;
            }
            int indent = line.length() - line.stripLeading().length();

            if (RELEASED_FROM.matcher(trimmed).matches()) {
                lastLineWasBullet = false;
                continue;
            }
            if (trimmed.startsWith("🤖") || trimmed.contains("Generated with [Claude Code]")) {
                continue;
            }

            Matcher bullet = BULLET.matcher(trimmed);
            String heading = bullet.matches() ? null : headingText(trimmed, lastLineWasBullet, lines, index);
            if (heading != null) {
                skipping = SKIPPED_HEADING.matcher(heading).matches();
                int level = markdownLevel(trimmed);
                if (KIND_HEADING.matcher(heading).matches()) {
                    // "### New": the items below are new, in the default area unless a sub-heading names one
                    sectionKind = Kind.of(heading);
                    sectionKindLevel = level;
                    sectionArea = null;
                } else {
                    // a sub-heading ("#### Replays" under "### New") keeps the kind; anything else ends it
                    if (!(sectionKind != null && sectionKindLevel > 0 && level > sectionKindLevel)) {
                        sectionKind = null;
                    }
                    sectionArea = GENERIC_HEADING.matcher(heading).matches() ? null : heading;
                }
                groupArea = null;
                groupIndent = -1;
                lastItem = null;
                lastLineWasBullet = false;
                continue;
            }
            if (skipping) {
                continue;
            }

            if (bullet.matches()) {
                String content = bullet.group(1).strip();
                if (content.isEmpty()) {
                    continue;
                }
                if (groupArea != null && indent > groupIndent) {
                    if (lastItem != null && indent > lastItemIndent && lastItemIndent > groupIndent) {
                        lastItem.details().add(content);
                    } else {
                        lastItem = addItem(areas, groupArea, content, sectionKind);
                        lastItemIndent = indent;
                    }
                } else if (groupArea == null && lastItem != null && indent > lastItemIndent) {
                    lastItem.details().add(content);
                } else {
                    groupArea = null;
                    groupIndent = -1;
                    Matcher group = BOLD_GROUP.matcher(content);
                    Matcher prefix = BOLD_PREFIX_COLON_INSIDE.matcher(content);
                    if (!prefix.matches()) {
                        prefix = BOLD_PREFIX.matcher(content);
                    }
                    if (KIND_PREFIX.matcher(content).matches()) {
                        // "**New:** text" is a tag, not an area called "New"
                        lastItem = addItem(areas, sectionArea, content, sectionKind);
                        lastItemIndent = indent;
                    } else if (group.matches()) {
                        groupArea = group.group(1).strip();
                        groupIndent = indent;
                        lastItem = null;
                    } else if (prefix.matches()) {
                        lastItem = addItem(areas, prefix.group(1).strip(), capitalize(prefix.group(2).strip()), sectionKind);
                        lastItemIndent = indent;
                    } else {
                        lastItem = addItem(areas, sectionArea, content, sectionKind);
                        lastItemIndent = indent;
                    }
                }
                lastLineWasBullet = true;
                continue;
            }

            if (lastLineWasBullet && lastItem != null) {
                appendContinuation(lastItem, trimmed);
                continue;
            }
            lastItem = addItem(areas, sectionArea, trimmed, sectionKind);
            lastItemIndent = indent;
            lastLineWasBullet = false;
        }

        List<Area> result = areas.values().stream().filter(area -> !area.items().isEmpty()).toList();
        return new ReleaseNotes(result, sourceUrl);
    }

    private static String headingText(String trimmed, boolean lastLineWasBullet, String[] lines, int index) {
        Matcher markdown = MARKDOWN_HEADING.matcher(trimmed);
        if (markdown.matches()) {
            return cleanHeading(markdown.group(1));
        }
        if (lastLineWasBullet) {
            return null;
        }
        Matcher bold = BOLD_LINE.matcher(trimmed);
        if (bold.matches()) {
            return cleanHeading(bold.group(1));
        }
        String candidate = cleanHeading(trimmed);
        if (candidate.length() > MAX_PLAIN_HEADING_LENGTH || candidate.endsWith(".") || candidate.contains(": ")) {
            return null;
        }
        if (GENERIC_HEADING.matcher(candidate).matches() || SKIPPED_HEADING.matcher(candidate).matches()) {
            return candidate;
        }
        String next = nextNonBlank(lines, index);
        return next != null && BULLET.matcher(next).matches() ? candidate : null;
    }

    private static String cleanHeading(String heading) {
        String cleaned = heading.strip();
        if (cleaned.startsWith("**") && cleaned.endsWith("**") && cleaned.length() > 4) {
            cleaned = cleaned.substring(2, cleaned.length() - 2).strip();
        }
        if (cleaned.endsWith(":")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1).strip();
        }
        return cleaned;
    }

    private static String nextNonBlank(String[] lines, int index) {
        for (int next = index + 1; next < lines.length; next++) {
            String trimmed = lines[next].strip();
            if (!trimmed.isEmpty()) {
                return trimmed;
            }
        }
        return null;
    }

    private static String capitalize(String text) {
        return !text.isEmpty() && Character.isLowerCase(text.charAt(0))
                ? Character.toUpperCase(text.charAt(0)) + text.substring(1)
                : text;
    }

    private static boolean containsBullet(String text) {
        return text.lines().map(String::strip).anyMatch(line -> BULLET.matcher(line).matches());
    }

    /** Adds an item; a "New:"-style prefix on the text wins over the kind of the section it is in. */
    private static Item addItem(Map<String, Area> areas, String areaName, String text, Kind sectionKind) {
        String name = areaName == null || areaName.isBlank() ? DEFAULT_AREA : areaName;
        Area area = areas.computeIfAbsent(name.toLowerCase(Locale.ROOT), key -> new Area(name, new ArrayList<>()));
        Kind kind = sectionKind;
        String itemText = text;
        Matcher prefix = KIND_PREFIX.matcher(text);
        if (prefix.matches()) {
            String word = prefix.group(1) != null ? prefix.group(1) : prefix.group(2) != null ? prefix.group(2) : prefix.group(3);
            kind = Kind.of(word);
            itemText = capitalize(prefix.group(4).strip());
        }
        Item item = new Item(itemText, kind);
        area.items().add(item);
        return item;
    }

    private static int markdownLevel(String trimmed) {
        int level = 0;
        while (level < trimmed.length() && trimmed.charAt(level) == '#') {
            level++;
        }
        return level;
    }

    private static void appendContinuation(Item item, String text) {
        List<String> details = item.details();
        if (details.isEmpty()) {
            item.text = item.text + " " + text;
        } else {
            int last = details.size() - 1;
            details.set(last, details.get(last) + " " + text);
        }
    }
}
