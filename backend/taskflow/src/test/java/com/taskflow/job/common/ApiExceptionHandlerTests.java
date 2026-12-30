package com.taskflow.job.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class ApiExceptionHandlerTests {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new ApiExceptionHandler())
                .addFilters(new RequestIdFilter())
                .build();
    }

    @Test
    void validationProblemIncludesFieldErrorsAndRequestMetadata() throws Exception {
        var result = mockMvc.perform(post("/test/validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andReturn();

        var body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(body.path("status").asInt()).isEqualTo(400);
        assertThat(body.path("code").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.path("path").asText()).isEqualTo("/test/validation");
        assertThat(body.path("errors").get(0).path("field").asText()).isEqualTo("name");
        assertThat(body.path("errors").get(0).path("message").asText()).isNotBlank();
        assertThat(body.path("correlationId").asText())
                .isEqualTo(result.getResponse().getHeader(RequestIdFilter.REQUEST_ID_HEADER));
    }

    @Test
    void malformedJsonReturnsBadRequestWithoutParserDetails() throws Exception {
        var result = mockMvc.perform(post("/test/validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andReturn();

        var responseBody = result.getResponse().getContentAsString();
        var body = objectMapper.readTree(responseBody);
        assertThat(body.path("code").asText()).isEqualTo("INVALID_REQUEST");
        assertThat(responseBody).doesNotContain("JsonParseException");
    }

    @Test
    void unexpectedProblemDoesNotExposeInternalExceptionMessage() throws Exception {
        var result = mockMvc.perform(post("/test/failure"))
                .andExpect(status().isInternalServerError())
                .andReturn();

        var responseBody = result.getResponse().getContentAsString();
        var body = objectMapper.readTree(responseBody);
        assertThat(body.path("code").asText()).isEqualTo("INTERNAL_ERROR");
        assertThat(responseBody).doesNotContain("database password leaked");
    }

    @Test
    void missingRoutesAndUnsupportedMethodsKeepTheirHttpStatus() throws Exception {
        var missing = mockMvc.perform(get("/test/missing"))
                .andExpect(status().isNotFound())
                .andReturn();
        var unsupportedMethod = mockMvc.perform(get("/test/validation"))
                .andExpect(status().isMethodNotAllowed())
                .andReturn();

        assertThat(objectMapper.readTree(missing.getResponse().getContentAsString()).path("code").asText())
                .isEqualTo("NOT_FOUND");
        assertThat(objectMapper.readTree(unsupportedMethod.getResponse().getContentAsString()).path("code").asText())
                .isEqualTo("METHOD_NOT_ALLOWED");
    }

    @RestController
    public static class TestController {

        @PostMapping("/test/validation")
        String validate(@Valid @RequestBody CreateRequest request) {
            return request.name();
        }

        @PostMapping("/test/failure")
        void fail() {
            throw new IllegalStateException("database password leaked");
        }
    }

    public record CreateRequest(@NotBlank String name) {
    }
}
