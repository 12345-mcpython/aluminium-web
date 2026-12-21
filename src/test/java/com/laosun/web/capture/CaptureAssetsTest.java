package com.laosun.web.capture;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

/**
 * The captured battle is bundled with the web application, together with the engine reconciliation the report page
 * shows. A missing resource would leave the page loading nothing; this keeps the bundle an explicit part of the build.
 */
class CaptureAssetsTest {

    private static final String ROOT = "captures/20261221_190958_458/";

    @Test
    void theCapturedBattleAndItsReconciliationAreOnTheClasspath() throws Exception {
        ClassPathResource report = new ClassPathResource(ROOT + "report.json");
        Assertions.assertTrue(report.exists(), "report.json is bundled");
        String json = new String(report.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Assertions.assertTrue(json.contains("\"id\": \"20261221_190958_458\""), "the report names the capture");
        Assertions.assertTrue(json.contains("\"reproduced\": 660"), "660 damage events reproduced");
        Assertions.assertTrue(json.contains("\"agree\": 53"), "the cast-by-cast replay agrees");

        Assertions.assertTrue(new ClassPathResource(ROOT + "events.jsonl.gz").exists(), "the raw recording is bundled");
        Assertions.assertTrue(new ClassPathResource(ROOT + "manifest.json").exists(), "the manifest is bundled");
    }
}
