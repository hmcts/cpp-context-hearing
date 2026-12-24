package uk.gov.moj.cpp.hearing.command.api.accesscontrol;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataOf;

import uk.gov.justice.services.test.utils.core.messaging.JsonEnvelopeBuilder;
import uk.gov.moj.cpp.accesscontrol.common.providers.UserAndGroupProvider;
import uk.gov.moj.cpp.accesscontrol.drools.Action;
import uk.gov.moj.cpp.accesscontrol.test.utils.BaseDroolsAccessControlTest;
import uk.gov.moj.cpp.hearing.command.api.accescontrol.RuleConstants;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.collect.ImmutableMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.kie.api.runtime.ExecutionResults;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class RuleConstantTest extends BaseDroolsAccessControlTest
{

    private Action action;

    @Mock
    private UserAndGroupProvider userAndGroupProvider;

    public RuleConstantTest()
    {
        super("COMMAND_API_SESSION");
    }

    @Test
    public void shouldAllowAuthorisedUserToInitiateHearing() throws JsonProcessingException {
        final Map<String, String> metadata = new HashMap();
        metadata.putIfAbsent("id", UUID.randomUUID().toString());
        metadata.putIfAbsent("name", "hearing.initiate");
        action = createActionFor(metadata);
        given(this.userAndGroupProvider.isMemberOfAnyOfTheSuppliedGroups(action, RuleConstants.getUsersForInitiateHearing())).willReturn(true);
        given(userAndGroupProvider.hasPermission(action, RuleConstants.expectedPermissionsForCase())).willReturn(true);
        final ExecutionResults results = executeRulesWith(action);
        assertSuccessfulOutcome(results);
        verify(userAndGroupProvider, times(1)).isMemberOfAnyOfTheSuppliedGroups(action, RuleConstants.getUsersForInitiateHearing());
        verify(userAndGroupProvider, times(1)).hasPermission(action, RuleConstants.expectedPermissionsForCase());

    }

    @Test
    public void shouldAllowAuthorisedUserWithPermissionToInitiateHearing() throws JsonProcessingException {
        final Map<String, String> metadata = new HashMap();
        metadata.putIfAbsent("id", UUID.randomUUID().toString());
        metadata.putIfAbsent("name", "hearing.initiate");
        action = createActionFor(metadata);
        given(this.userAndGroupProvider.isMemberOfAnyOfTheSuppliedGroups(action, RuleConstants.getUsersForInitiateHearing())).willReturn(false);
        given(userAndGroupProvider.hasPermission(action, RuleConstants.expectedPermissionsForCase())).willReturn(true);
        final ExecutionResults results = executeRulesWith(action);
        assertSuccessfulOutcome(results);
        verify(userAndGroupProvider, times(1)).isMemberOfAnyOfTheSuppliedGroups(action, RuleConstants.getUsersForInitiateHearing());
        verify(userAndGroupProvider, times(1)).hasPermission(action, RuleConstants.expectedPermissionsForCase());

    }

    @Test
    public void shouldNotAllowUnauthorisedUserToInitiateHearing() throws JsonProcessingException {
        final Map<String, String> metadata = new HashMap();
        metadata.putIfAbsent("id", UUID.randomUUID().toString());
        metadata.putIfAbsent("name", "hearing.initiate");
        action = createActionFor(metadata);
        given(this.userAndGroupProvider.isMemberOfAnyOfTheSuppliedGroups(action, RuleConstants.getUsersForInitiateHearing())).willReturn(false);
        given(userAndGroupProvider.hasPermission(action, RuleConstants.expectedPermissionsForCase())).willReturn(false);
        final ExecutionResults results = executeRulesWith(action);
        assertFailureOutcome(results);
        verify(userAndGroupProvider, times(1)).isMemberOfAnyOfTheSuppliedGroups(action, RuleConstants.getUsersForInitiateHearing());
        verify(userAndGroupProvider, times(1)).hasPermission(action, RuleConstants.expectedPermissionsForCase());

    }

    @Test
    public void shouldBuildBulkResultingForEnforcementPermissionAsJson() throws Exception {
        final JsonNode permission = new ObjectMapper().readTree(RuleConstants.bulkResultingForEnforcementAccessPermission());

        assertThat(permission.size(), is(2));
        assertThat(permission.get("object").asText(), is("Bulk resulting for Enforcement"));
        assertThat(permission.get("action").asText(), is("Home page link"));
    }

    @Test
    public void shouldMatchQuerySideBulkResultingForEnforcementPermission() {
        assertThat(RuleConstants.bulkResultingForEnforcementAccessPermission(),
                is("{\"object\":\"Bulk resulting for Enforcement\",\"action\":\"Home page link\"}"));
    }

    @Override
    protected Map<Class<?>, Object> getProviderMocks() {
        return ImmutableMap.<Class<?>, Object>builder().put(UserAndGroupProvider.class, userAndGroupProvider).build();
    }

    @Override
    protected Action createActionFor(final Map<String, String> metadata) {
        JsonEnvelopeBuilder jsonEnvelopeBuilder = JsonEnvelopeBuilder.envelope().withPayloadOf(UUID.randomUUID().toString(), "caseId");
        return new Action(jsonEnvelopeBuilder.with(metadataOf(UUID.randomUUID().toString(), metadata.get("name"))).build());
    }
}