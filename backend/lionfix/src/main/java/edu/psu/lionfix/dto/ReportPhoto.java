package edu.psu.lionfix.dto;

// Photo data passed from the HTTP controller to the submission service.
public record ReportPhoto(
        String filename,
        String contentType,
        byte[] bytes) {
}

