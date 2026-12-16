package com.faforever.moderatorclient.api.domain;

import com.faforever.commons.api.dto.Avatar;
import com.faforever.commons.api.elide.ElideNavigatorOnCollection;
import com.faforever.moderatorclient.api.FafApiCommunicationService;
import com.faforever.moderatorclient.config.EnvironmentProperties;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AvatarServiceTest {
    private final FafApiCommunicationService fafApi = mock();
    private final AvatarService service = new AvatarService(fafApi, mock(), new EnvironmentProperties());
    private final List<String> routes = new ArrayList<>();

    @Test
    void repeatedLoadsUseDifferentQueriesToBypassTheServerCache() {
        when(fafApi.getPage(eq(Avatar.class), any(), anyInt(), anyInt(), any(Map.class))).thenAnswer(invocation -> {
            routes.add(invocation.<ElideNavigatorOnCollection<Avatar>>getArgument(1).build());
            return List.of();
        });

        service.getAllAvatars();
        service.getAllAvatars();
        service.getAllAvatarsPage(1, 100);

        assertThat(routes.stream().distinct().count(), is(3L));
        routes.forEach(route -> assertThat(route, matchesPattern(".*filter=id=gt=\"?-\\d+\"?.*")));
    }

    @Test
    void searchKeepsItsConditionWhenBypassingTheServerCache() {
        when(fafApi.getAll(eq(Avatar.class), any())).thenAnswer(invocation -> {
            routes.add(invocation.<ElideNavigatorOnCollection<Avatar>>getArgument(1).build());
            return List.of();
        });

        service.findAvatarsByTooltip("Winner");
        service.findAvatarsByTooltip("Winner");

        assertThat(routes.get(0), containsString("tooltip==\"Winner\""));
        assertThat(routes.get(0), containsString(";id=gt="));
        assertThat(routes.get(0), not(is(routes.get(1))));
    }
}
