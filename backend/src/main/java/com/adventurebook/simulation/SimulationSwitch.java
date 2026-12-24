package com.adventurebook.simulation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tells the client whether to offer the simulation. The only part that is always there. */
@RestController
class SimulationSwitch {

    record Status(boolean enabled) {
    }

    private final Status status;

    SimulationSwitch(@Value("${" + OnlyInSimulation.SETTING + ":false}") boolean enabled) {
        this.status = new Status(enabled);
    }

    @GetMapping("/api/simulation")
    Status status() {
        return status;
    }
}
