package uk.gov.moj.cpp.hearing.command.handler.service.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static uk.gov.moj.cpp.hearing.test.ResultsValidatorContract.PATH;
import static uk.gov.moj.cpp.hearing.test.ResultsValidatorContract.specification;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class ResultsValidatorContractFingerprintTest {

    // Update only after reviewing the published operation and all referenced schemas.
    private static final String APPROVED_SHA256 = "e227856031b57d35ce11569e2a8c835956e54becaecc2ae1c407387945926757";

    @Test
    void shouldMatchApprovedValidationContract() throws Exception {
        assertEquals(APPROVED_SHA256, fingerprint(specification()),
                "Review the Results Validator API change before updating APPROVED_SHA256");
    }

    @Test
    void detectsOptionalNestedFieldsButIgnoresUnrelatedPaths() throws Exception {
        final ObjectNode spec = specification();
        ((ObjectNode) spec.required("paths")).putObject("/unrelated");
        assertEquals(APPROVED_SHA256, fingerprint(spec));
        ((ObjectNode) spec.requiredAt("/components/schemas/Prompt/properties"))
                .putObject("newOptionalField").put("type", "string");
        assertNotEquals(APPROVED_SHA256, fingerprint(spec));
    }

    private String fingerprint(final JsonNode spec) throws Exception {
        final Map<String, JsonNode> contract = new TreeMap<>();
        final JsonNode path = spec.required("paths").required(PATH);
        contract.put(PATH, path);
        collectReferences(spec, path, contract);

        final ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
        final byte[] canonical = mapper.writeValueAsBytes(mapper.convertValue(contract, Map.class));
        final byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical);
        return HexFormat.of().formatHex(digest);
    }

    private void collectReferences(final JsonNode spec, final JsonNode node, final Map<String, JsonNode> contract) {
        if (node.has("$ref")) {
            final String ref = node.get("$ref").asText();
            final JsonNode target = spec.requiredAt(ref.substring(1));
            if (contract.putIfAbsent(ref, target) == null) {
                collectReferences(spec, target, contract);
            }
        }
        node.forEach(child -> collectReferences(spec, child, contract));
    }
}
