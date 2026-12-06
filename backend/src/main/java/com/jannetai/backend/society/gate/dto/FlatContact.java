package com.jannetai.backend.society.gate.dto;

/** A resident of the flat the guard may phone when nobody answers in the app. */
public record FlatContact(String name, String role, String mobileNumber) {
}
