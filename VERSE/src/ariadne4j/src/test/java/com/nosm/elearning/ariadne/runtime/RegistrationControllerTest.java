package com.nosm.elearning.ariadne.runtime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pins the regbooth's registration contract. A valid register call enlists the
 * avatar and answers {@code ENLISTED}; a missing avatar key or name, or an
 * unknown action, answers {@code REJECTED} with the reason. Registration is
 * idempotent. Each method dirties the context so one method's enlistment never
 * leaks into the next.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class RegistrationControllerTest {

    private static final String UUID_1 = "00000000-0000-0000-0000-000000000001";

    @Autowired MockMvc mvc;

    @Test void a_valid_registration_enlists_and_answers_enlisted() throws Exception {
        mvc.perform(post("/Users")
                .param("action", "register")
                .param("aKey", UUID_1)
                .param("av", "Learner One"))
           .andExpect(status().isOk())
           .andExpect(content().string("ENLISTED"));
    }

    @Test void registering_the_same_avatar_twice_still_answers_enlisted() throws Exception {
        mvc.perform(post("/Users").param("action", "register").param("aKey", UUID_1).param("av", "Learner One"))
           .andExpect(status().isOk())
           .andExpect(content().string("ENLISTED"));
        mvc.perform(post("/Users").param("action", "register").param("aKey", UUID_1).param("av", "Learner One"))
           .andExpect(status().isOk())
           .andExpect(content().string("ENLISTED"));
    }

    @Test void a_missing_avatar_key_is_rejected() throws Exception {
        mvc.perform(post("/Users").param("action", "register").param("av", "Learner One"))
           .andExpect(status().isConflict())
           .andExpect(content().string("REJECTED: missing avatar key"));
    }

    @Test void a_missing_avatar_name_is_rejected() throws Exception {
        mvc.perform(post("/Users").param("action", "register").param("aKey", UUID_1))
           .andExpect(status().isConflict())
           .andExpect(content().string("REJECTED: missing avatar name"));
    }

    @Test void an_unknown_action_is_rejected() throws Exception {
        mvc.perform(post("/Users").param("action", "unsubscribe").param("aKey", UUID_1).param("av", "Learner One"))
           .andExpect(status().isConflict())
           .andExpect(content().string("REJECTED: unknown action"));
    }
}
