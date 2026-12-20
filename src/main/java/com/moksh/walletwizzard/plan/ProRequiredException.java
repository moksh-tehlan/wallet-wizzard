package com.moksh.walletwizzard.plan;

/** A Pro feature, or a Free allowance used up: the app answers with its upgrade screen (HTTP 402). */
public class ProRequiredException extends RuntimeException {
    private final String feature;

    public ProRequiredException(String feature, String message) {
        super(message);
        this.feature = feature;
    }

    public String feature() {
        return feature;
    }
}
