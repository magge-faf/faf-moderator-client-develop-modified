package com.faforever.moderatorclient.mapstruct;

import com.faforever.commons.api.dto.ModerationReport;
import com.faforever.moderatorclient.config.JsonApiConfig;
import com.faforever.moderatorclient.ui.domain.ModerationReportFX;
import com.faforever.moderatorclient.ui.domain.PlayerFX;
import com.github.jasminb.jsonapi.ResourceConverter;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportWithReducedFieldsMappingTest {

    private static final String RESPONSE = """
            {"data":[{"type":"moderationReport","id":"1",
              "attributes":{"reportStatus":"AWAITING","reportDescription":"text"},
              "relationships":{
                "reporter":{"data":{"type":"player","id":"10"}},
                "reportedUsers":{"data":[{"type":"player","id":"11"}]},
                "lastModerator":{"data":null},
                "game":{"data":{"type":"game","id":"20"}}}}],
             "included":[
              {"type":"player","id":"10","attributes":{"login":"reporter"},"relationships":{"bans":{"data":[]}}},
              {"type":"player","id":"11","attributes":{"login":"offender"},
                "relationships":{"bans":{"data":[{"type":"banInfo","id":"30"}]}}},
              {"type":"banInfo","id":"30","attributes":{"reason":"why","level":"GLOBAL"},
                "relationships":{"author":{"data":{"type":"player","id":"99"}},"revokeAuthor":{"data":null}}},
              {"type":"game","id":"20","attributes":{"name":"a game","validity":"VALID"},
                "relationships":{"mapVersion":{"data":{"type":"mapVersion","id":"40"}}}},
              {"type":"mapVersion","id":"40","attributes":{"width":512,"height":256,
                "thumbnailUrlLarge":"https://content.example.test/map.png"}}]}
            """;

    @Test
    void mapsAReportThatHasOnlyTheRequestedFields() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(JsonApiConfig.class);
            context.scan("com.faforever.moderatorclient.mapstruct");
            context.refresh();
            ModerationReport dto = context.getBean("defaultResourceConverter", ResourceConverter.class)
                    .readDocumentCollection(RESPONSE.getBytes(StandardCharsets.UTF_8), ModerationReport.class)
                    .get().getFirst();

            ModerationReportFX report = context.getBean(ModerationReportMapper.class).map(dto);

            assertEquals("reporter", report.getReporter().getLogin());
            assertEquals("a game", report.getGame().getName());
            assertEquals(512, report.getGame().getMapVersion().getWidth());
            PlayerFX offender = report.getReportedUsers().iterator().next();
            assertEquals("why", offender.getBans().iterator().next().getReason());
            assertTrue(offender.getNames().isEmpty());
            assertTrue(offender.getUniqueIdAssignments().isEmpty());
            assertTrue(offender.getAccountLinks().isEmpty());
            assertTrue(offender.getAvatarAssignments().isEmpty());
        }
    }
}
