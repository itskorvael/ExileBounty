package io.github.itskorvael.exilebounty.gate;

/**
 * Which end of a pair a gate is. Travel is strictly one-way: a SOURCE is the
 * portal you step into, a LANDING is the portal you arrive beside and is inert.
 */
public enum GateRole {
    SOURCE,
    LANDING
}
