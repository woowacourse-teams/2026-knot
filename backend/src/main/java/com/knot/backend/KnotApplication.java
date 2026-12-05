package com.knot.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class KnotApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(KnotApplication.class);
        String openAiKey = System.getenv("OPENAI_API_KEY");
        if (openAiKey != null && !openAiKey.isBlank()) {
            application.setAdditionalProfiles("openai");
        }
        application.run(args);
    }
}
