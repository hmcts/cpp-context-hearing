package uk.gov.moj.cpp.hearing.test;

public final class ResultsValidatorResponses {

    private ResultsValidatorResponses() {
    }

    public static final String VALID = """
            {
              "validationId": "11111111-1111-1111-1111-111111111111",
              "timestamp": "2026-01-01T00:00:00Z",
              "mode": "advisory",
              "rulesEvaluated": [],
              "isValid": true,
              "errors": {
                "errorMessages": [],
                "validationIssues": []
              },
              "warnings": [],
              "processingTimeMs": 0
            }
            """;

    public static final String INVALID = """
            {
              "validationId": "22222222-2222-2222-2222-222222222222",
              "timestamp": "2026-01-01T00:00:00Z",
              "mode": "advisory",
              "rulesEvaluated": [
                "DR-SENT-001"
              ],
              "isValid": false,
              "errors": {
                "errorMessages": [
                  "Sentence result is invalid for offence"
                ],
                "validationIssues": [
                  {
                    "ruleId": "DR-SENT-001",
                    "severity": "ERROR",
                    "affectedResultCodes": [],
                    "affectedOffences": [
                      {
                        "offenceId": "11111111-1111-1111-1111-111111111111",
                        "offenceTitle": "Theft",
                        "message": "Sentence result is invalid for offence"
                      }
                    ],
                    "affectedDefendants": [],
                    "validationLevel": "OFFENCE"
                  }
                ]
              },
              "warnings": [],
              "processingTimeMs": 0
            }
            """;
}
