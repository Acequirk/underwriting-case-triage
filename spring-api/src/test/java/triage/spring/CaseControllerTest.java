package triage.spring;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "triage.seed-demo=false")
@AutoConfigureMockMvc
class CaseControllerTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    static final String LOW = """
        {"applicantRef":"SPRING-UAT","productType":"TERM_LIFE","sumAssured":100000,
         "age":30,"smoker":false,"bmi":22.0,"occupationClass":1,"priorClaims":false,
         "countryRisk":"LOW","pep":false,"docsComplete":true,"actor":"intake"}
        """;

    long submit(String body) throws Exception {
        String response = mvc.perform(post("/cases").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return mapper.readTree(response).get("id").asLong();
    }

    @Test void missingAndMalformedFieldsAreRejected() throws Exception {
        mvc.perform(post("/cases").contentType(MediaType.APPLICATION_JSON).content("{}"))
           .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isArray())
           .andExpect(jsonPath("$.errors").value(org.hamcrest.Matchers.hasItems("docsComplete is required","smoker is required")));
        mvc.perform(post("/cases").contentType(MediaType.APPLICATION_JSON).content(LOW.replace("\"age\":30", "\"age\":30.5")))
           .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0]").value("age must be a whole number"));
    }

    @Test void completeWorkflowAndAudit() throws Exception {
        long id = submit(LOW);
        mvc.perform(get("/cases/{id}", id)).andExpect(jsonPath("$.route").value("FAST_TRACK"));
        mvc.perform(post("/cases/{id}/assign", id).contentType(MediaType.APPLICATION_JSON).content("{\"assignee\":\"Alex\",\"authority\":\"JUNIOR\"}"))
           .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ASSIGNED"));
        mvc.perform(post("/cases/{id}/decision", id).contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"Alex\",\"decision\":\"APPROVE\"}"))
           .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DECIDED"))
           .andExpect(jsonPath("$.audit[3].action").value("DECISION"));
    }

    @Test void missingDocumentsPauseClockUntilReceived() throws Exception {
        long id = submit(LOW.replace("\"docsComplete\":true", "\"docsComplete\":false"));
        mvc.perform(get("/cases/{id}", id)).andExpect(jsonPath("$.slaStatus").value("PAUSED"))
           .andExpect(jsonPath("$.dueAt").doesNotExist());
        mvc.perform(post("/cases/{id}/documents", id).contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"ops\"}"))
           .andExpect(status().isOk()).andExpect(jsonPath("$.slaStatus").value("ON_TRACK"))
           .andExpect(jsonPath("$.dueAt").isString());
    }

    @Test void pepRequiresSeniorAndCannotBeDowngraded() throws Exception {
        long id = submit(LOW.replace("\"pep\":false", "\"pep\":true"));
        mvc.perform(get("/cases/{id}", id)).andExpect(jsonPath("$.route").value("SENIOR_REVIEW"))
           .andExpect(jsonPath("$.forcedSeniorReview").value(true));
        mvc.perform(post("/cases/{id}/assign", id).contentType(MediaType.APPLICATION_JSON).content("{\"assignee\":\"Alex\",\"authority\":\"JUNIOR\"}"))
           .andExpect(status().isConflict());
        mvc.perform(post("/cases/{id}/override", id).contentType(MediaType.APPLICATION_JSON).content("{\"actor\":\"Dana\",\"route\":\"STANDARD\",\"reason\":\"Requested by reviewer\"}"))
           .andExpect(status().isConflict());
    }
}
