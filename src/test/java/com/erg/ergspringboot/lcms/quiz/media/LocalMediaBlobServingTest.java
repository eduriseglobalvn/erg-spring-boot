package com.erg.ergspringboot.lcms.quiz.media;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

class LocalMediaBlobServingTest {

    private static final String BLOB = "/api/v1/lcms/media/blob/quiz-media/";

    @EnableWebMvc
    static class Mvc {
    }

    @TempDir
    Path root;

    @Test
    void servesAStoredPictureAtItsPublicUrl() throws Exception {
        store("quiz-media/erg/ab/abc.jpg");
        store("quiz-media/erg/ab/abc.svg");
        Files.write(root.resolve("outside.jpg"), new byte[] {9});
        try (var context = context()) {
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
            mvc.perform(get(context.getBean(MediaStorageAdapter.class).publicUrl("quiz-media/erg/ab/abc.jpg")))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("image/jpeg"))
                    .andExpect(content().bytes(new byte[] {1, 2, 3}));
            mvc.perform(get(BLOB + "erg/ab/missing.jpg")).andExpect(status().isNotFound());
            mvc.perform(get(BLOB + "erg/ab/abc.svg")).andExpect(status().isNotFound());
            mvc.perform(get(BLOB + "x/../../outside.jpg")).andExpect(status().isNotFound());
        }
    }

    private void store(String key) throws Exception {
        Path file = root.resolve(key);
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[] {1, 2, 3});
    }

    private AnnotationConfigWebApplicationContext context() {
        var context = new AnnotationConfigWebApplicationContext();
        var properties = Map.<String, Object>of(
                "erg.quiz.media.local-root", root.toString(),
                "erg.quiz.media.signing-secret", "media-signing-test-key-with-32-bytes-minimum");
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", properties));
        context.setServletContext(new MockServletContext());
        context.register(Mvc.class, MediaStorageConfig.class);
        context.refresh();
        return context;
    }
}
