package uk.gov.moj.cpp.hearing.query.api.accesscontrol;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

public class RuleConstantsTest {

    @Test
    public void shouldBuildBulkResultingForEnforcementPermissionAsJson() throws Exception {
        final JsonNode permission = new ObjectMapper().readTree(RuleConstants.bulkResultingForEnforcementAccessPermission());

        assertThat(permission.size(), is(2));
        assertThat(permission.get("object").asText(), is("Bulk resulting for Enforcement"));
        assertThat(permission.get("action").asText(), is("Home page link"));
    }
}
