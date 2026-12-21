package com.faforever.moderatorclient.ui;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Link to the external page that compares two accounts by user id. */
public final class PairCompareLink {
    public static final String DEFAULT_BASE_URL = "https://xenostation.tailef4dd6.ts.net/pair";

    private PairCompareLink() {
    }

    /**
     * {@code base?a=<idA>&b=<idB>}; a blank base falls back to the default, a query already on it is replaced,
     * and a #fragment stays after the new query.
     */
    public static String build(String baseUrl, String idA, String idB) {
        String base = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.trim();
        String fragment = "";
        int fragmentStart = base.indexOf('#');
        if (fragmentStart >= 0) {
            fragment = base.substring(fragmentStart);
            base = base.substring(0, fragmentStart);
        }
        int queryStart = base.indexOf('?');
        if (queryStart >= 0) {
            base = base.substring(0, queryStart);
        }
        return base + "?a=" + URLEncoder.encode(idA, StandardCharsets.UTF_8)
                + "&b=" + URLEncoder.encode(idB, StandardCharsets.UTF_8) + fragment;
    }
}
