package com.faforever.moderatorclient.ui.main_window;

import com.faforever.moderatorclient.ui.domain.BanInfoFX;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import com.faforever.moderatorclient.ui.domain.UniqueIdAssignmentFx;
import com.faforever.moderatorclient.ui.domain.UniqueIdFx;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

class SmurfVillageMatchingTest {

    static PlayerFX player(String id, String ip, String... hashes) {
        PlayerFX player = new PlayerFX();
        player.setId(id);
        player.setLogin("login-" + id);
        player.setRecentIpAddress(ip);
        for (String hash : hashes) {
            UniqueIdFx uniqueId = new UniqueIdFx();
            uniqueId.setHash(hash);
            UniqueIdAssignmentFx assignment = new UniqueIdAssignmentFx();
            // assignments are kept in a set and compare by id
            assignment.setId(id + "-" + hash);
            assignment.setUniqueId(uniqueId);
            player.getUniqueIdAssignments().add(assignment);
        }
        return player;
    }

    @Test
    void attributeValuesComeFromTheAccountOrItsHardwareIds() {
        PlayerFX player = player("1", "1.2.3.4", "h1", " ", "h2");

        assertThat(SmurfLookupAttribute.IP.values(player), is(Set.of("1.2.3.4")));
        assertThat(SmurfLookupAttribute.HASH.values(player), is(Set.of("h1", "h2")));
        assertThat(SmurfLookupAttribute.UUID.values(player), is(empty()));
        assertThat(SmurfLookupAttribute.HASH.displayName(), is("hash"));
    }

    @Test
    void matchingValuesKeepsQueryOrderAndOnlySharedValues() {
        PlayerFX player = player("1", null, "h2", "h3");

        assertThat(SmurfVillageMatching.matchingValues(player, SmurfLookupAttribute.HASH, List.of("h3", "h1", "h2")),
                contains("h3", "h2"));
    }

    @Test
    void groupByMatchedAttributeSplitsCombinedResultPerAttribute() {
        PlayerFX current = player("1", "1.2.3.4", "h1");
        PlayerFX sharesHash = player("2", "9.9.9.9", "h1");
        PlayerFX sharesIp = player("3", "1.2.3.4");
        Map<SmurfLookupAttribute, Set<String>> queried = new LinkedHashMap<>();
        queried.put(SmurfLookupAttribute.HASH, Set.of("h1"));
        queried.put(SmurfLookupAttribute.IP, Set.of("1.2.3.4"));

        Map<SmurfLookupAttribute, List<PlayerFX>> groups =
                SmurfVillageMatching.groupByMatchedAttribute(List.of(current, sharesHash, sharesIp), queried, "1");

        assertThat(groups.get(SmurfLookupAttribute.HASH), contains(current, sharesHash));
        assertThat(groups.get(SmurfLookupAttribute.IP), contains(current, sharesIp));
    }

    @Test
    void groupByMatchedAttributeGivesUpOnAnAccountMatchingNoQueriedValue() {
        Map<SmurfLookupAttribute, Set<String>> queried = Map.of(SmurfLookupAttribute.HASH, Set.of("h1"));

        assertThat(SmurfVillageMatching.groupByMatchedAttribute(
                List.of(player("1", null), player("2", null, "h2")), queried, "1"), is(nullValue()));
    }

    @Test
    void matchingIgnoresCaseLikeTheApiFilter() {
        PlayerFX player = player("2", null, "ABC");

        assertThat(SmurfVillageMatching.matchingValues(player, SmurfLookupAttribute.HASH, List.of("abc")), contains("abc"));
    }

    @Test
    void otherAccountsDropsTheCheckedAccountAndDuplicates() {
        PlayerFX other = player("2", null);

        assertThat(SmurfVillageMatching.otherAccounts(List.of(player("1", null), other, player("2", null)), "1"),
                contains(other));
    }

    @Test
    void thresholdProbeLimitLeavesRoomForTheCheckedAccount() {
        assertThat(SmurfVillageMatching.thresholdProbeLimit(10, false), is(11));
        assertThat(SmurfVillageMatching.thresholdProbeLimit(10, true), is(12));
        assertThat(SmurfVillageMatching.thresholdProbeLimit(Integer.MAX_VALUE, true), is(Integer.MAX_VALUE));
    }

    @Test
    void lookupHeaderListsFewValuesAndCountsMany() {
        assertThat(SmurfVillageMatching.lookupHeader("hash", List.of("a", "b")), is("\n[hash]  a|b"));
        assertThat(SmurfVillageMatching.lookupHeader("hash", List.of("a", "b", "c", "d")),
                is("\n[hash]  4 values queried"));
    }

    @Test
    void accountLineShowsBanState() {
        PlayerFX active = player("1", null);
        PlayerFX permBanned = player("2", null);
        permBanned.getBans().add(new BanInfoFX());
        PlayerFX tempBanned = player("3", null);
        OffsetDateTime expiry = OffsetDateTime.of(2999, 1, 2, 3, 4, 0, 0, ZoneOffset.UTC);
        tempBanned.getBans().add(new BanInfoFX().setExpiresAt(expiry));

        assertThat(SmurfVillageMatching.accountLine(active), is("\n    +  login-1  id: 1   ACTIVE"));
        assertThat(SmurfVillageMatching.accountLine(permBanned), is("\n    -  login-2  id: 2   PERM-BANNED"));
        assertThat(SmurfVillageMatching.accountLine(tempBanned),
                is("\n    ~  login-3  id: 3   TEMP-BANNED until 2999-01-02 03:04"));
        assertThat(SmurfVillageMatching.isBanned(active), is(false));
        assertThat(SmurfVillageMatching.isBanned(permBanned), is(true));
    }
}
