package edu.psu.lionfix.dto;

// Administrator's decision about completed work.
public record ResolutionRequest(String status, String note) {
}