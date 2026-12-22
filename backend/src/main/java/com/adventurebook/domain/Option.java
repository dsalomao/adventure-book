package com.adventurebook.domain;

/**
 * A choice offered at the end of a section.
 *
 * @param consequence null when the choice has no effect on the player
 */
public record Option(String description, int gotoId, Consequence consequence) {
}
