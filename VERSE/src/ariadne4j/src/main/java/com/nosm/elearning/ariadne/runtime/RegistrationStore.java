package com.nosm.elearning.ariadne.runtime;

/**
 * Records which avatars have enlisted at the registration booth so the booth
 * can hand them a bracelet and the runtime can serve the map they pick.
 *
 * <p>Enlistment is a per-run gate, kept in the running process rather than in
 * the map data store, mirroring {@link com.nosm.elearning.ariadne.authoring.SessionCounters}
 * (a session is ephemeral by design). A subclass could persist this to the
 * {@code users} Mongo collection without changing the controller.
 */
public interface RegistrationStore {

    /**
     * Records the avatar as enlisted. Idempotent: re-enlisting the same avatar
     * key simply refreshes its record.
     */
    void enlist(String avatarKey, String avatarName);

    /**
     * Whether the avatar is currently enlisted.
     */
    boolean isEnlisted(String avatarKey);
}
