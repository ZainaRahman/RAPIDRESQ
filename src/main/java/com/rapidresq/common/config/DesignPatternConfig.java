package com.rapidresq.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.rapidresq.operator.service.IncidentStateMachine;


@Configuration
public class DesignPatternConfig {

    @Bean
    public IncidentStateMachine incidentStateMachine() {
        return IncidentStateMachine.getInstance();
    }
}
