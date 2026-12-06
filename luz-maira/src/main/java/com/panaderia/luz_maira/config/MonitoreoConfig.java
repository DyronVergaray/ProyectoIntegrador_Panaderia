package com.panaderia.luz_maira.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Activa las tareas programadas (@Scheduled) que usa MonitoreoService para vigilar el sistema. */
@Configuration
@EnableScheduling
public class MonitoreoConfig {
}
