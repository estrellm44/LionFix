package workflow;

import java.util.Objects;

/** The signed-in user asking for a status change. */
public record Actor(long userId, Role role) {

    public Actor {
        Objects.requireNonNull(role, "role must not be null");
    }
}
