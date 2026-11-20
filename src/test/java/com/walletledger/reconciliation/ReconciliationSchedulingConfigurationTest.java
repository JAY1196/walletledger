package com.walletledger.reconciliation;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReconciliationSchedulingConfigurationTest {

    @Test
    void enablesSchedulingWhenPropertyIsTrue() {
        try (AnnotationConfigApplicationContext context = newContext(
                Map.of("walletledger.reconciliation.enabled", "true"))) {

            assertFalse(
                    context.getBeansOfType(
                            ScheduledAnnotationBeanPostProcessor.class
                    ).isEmpty(),
                    "Scheduling should be activated when enabled=true."
            );
        }
    }

    @Test
    void disablesSchedulingWhenPropertyIsFalse() {
        try (AnnotationConfigApplicationContext context = newContext(
                Map.of("walletledger.reconciliation.enabled", "false"))) {

            assertTrue(
                    context.getBeansOfType(
                            ScheduledAnnotationBeanPostProcessor.class
                    ).isEmpty(),
                    "Scheduling should remain disabled when enabled=false."
            );
        }
    }

    @Test
    void disablesSchedulingWhenPropertyIsMissing() {
        try (AnnotationConfigApplicationContext context = newContext(Map.of())) {

            assertTrue(
                    context.getBeansOfType(
                            ScheduledAnnotationBeanPostProcessor.class
                    ).isEmpty(),
                    "Scheduling should remain disabled when the property is missing."
            );
        }
    }

    private AnnotationConfigApplicationContext newContext(
            Map<String, Object> properties
    ) {
        AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext();

        if (!properties.isEmpty()) {
            context.getEnvironment()
                    .getPropertySources()
                    .addFirst(new MapPropertySource(
                            "reconciliationTestProperties",
                            properties
                    ));
        }

        context.register(ReconciliationSchedulingConfiguration.class);
        context.refresh();

        return context;
    }
}