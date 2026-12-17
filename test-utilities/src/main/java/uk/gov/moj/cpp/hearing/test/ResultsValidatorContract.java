package uk.gov.moj.cpp.hearing.test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Objects;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.Response;
import com.atlassian.oai.validator.report.ValidationReport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;

public final class ResultsValidatorContract {

    public static final String PATH = "/api/validation/validate";
    private static final OpenApiInteractionValidator VALIDATOR = createValidator();

    private ResultsValidatorContract() {
    }

    public static ObjectNode specification() {
        try (InputStream stream = ResultsValidatorContract.class.getResourceAsStream("/openapi/openapi-spec.yml")) {
            return new YAMLMapper().readValue(Objects.requireNonNull(stream, "Missing Results Validator API jar"), ObjectNode.class);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static OpenApiInteractionValidator createValidator() {
        final ObjectNode spec = specification();
        // Close DTOs for Hearing, preserving explicitly open maps such as ErrorResponse.details.
        spec.at("/components/schemas").forEach(ResultsValidatorContract::closeObjects);
        // Hearing's stubs follow a stricter rule than the provider's 26.38 contract, which allows
        // isValid to be omitted. A missing decision deserializes to null and blocks sharing when
        // share-blocking is enabled. Remove this override once the API requires isValid.
        ((ObjectNode) spec.at("/components/schemas/DraftValidationResponse")).withArray("required").add("isValid");
        return OpenApiInteractionValidator.createForInlineApiSpecification(spec.toString()).build();
    }

    private static void closeObjects(final JsonNode node) {
        if ("object".equals(node.path("type").asText()) && !node.has("additionalProperties")) {
            ((ObjectNode) node).put("additionalProperties", false);
        }
        node.forEach(ResultsValidatorContract::closeObjects);
    }

    public static void assertValid(final Request request, final Response response) {
        final ValidationReport report = VALIDATOR.validate(request, response);
        if (report.hasErrors()) {
            throw new AssertionError("Results Validator contract violation: " + report.getMessages());
        }
    }
}
