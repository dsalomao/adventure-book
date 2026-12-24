package com.adventurebook.simulation;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The class is there only with the setting {@code simulation.enabled=true}. Nothing outside this
 * package uses the simulation, so without the setting the application is the same as without it.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ConditionalOnBooleanProperty(OnlyInSimulation.SETTING)
@interface OnlyInSimulation {

    String SETTING = "simulation.enabled";
}
