package com.roblocraft.client;

import com.roblocraft.Roblocraft;

final class AutotestResults {
    private static int checks, failures;
    private static boolean started;
    private static final String RUN = System.getProperty("roblocraft.autotest.runId", "missing");

    static synchronized void start(String scenario) {
        if (started) return;
        started = true;
        Roblocraft.LOGGER.info("[RoblocraftTest] scenario={} start runId={}", scenario, RUN);
    }

    static synchronized void check(String scenario, String name, boolean passed, Object value) {
        checks++;
        if (!passed) failures++;
        Roblocraft.LOGGER.info("[RoblocraftTest] scenario={} check={} {} value={}", scenario, name, passed ? "PASS" : "FAIL", value);
    }

    static synchronized void fail(String scenario, String name, Object value) {
        failures++;
        Roblocraft.LOGGER.error("[RoblocraftTest] scenario={} harness={} FAIL value={}", scenario, name, value);
    }

    static synchronized void finish(String scenario) {
        Roblocraft.LOGGER.info("[RoblocraftTest] scenario={} check=zero_failures {} checks={} failures={} runId={}",
            scenario, failures == 0 ? "PASS" : "FAIL", checks, failures, RUN);
    }
}
