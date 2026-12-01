@v1 @api @scene @engine @ops
Feature: Loading and removing region scenes in world
  A Scene asset names an OpenSimulator region snapshot (OAR) stored in the
  scene folder (ARIADNE_OAR_DIR). When a learner walks into a node whose asset
  is a Scene, the region swaps to that scene: the previous scene's objects are
  removed and the new scene's archive is merged in, leaving the Ariadne
  controller prims and everything else in the region untouched. This is the
  in-world slice of the Scene asset type.

  In OpenSimulator an OAR merge adds objects and assets but, because the
  loader assigns fresh UUIDs to every object as it restores them, there is no
  built-in "unload this OAR" command. The service therefore records the set of
  object UUIDs each load actually created (a ledger) and "unload" deletes
  exactly those objects via the region console, which is the surgical inverse
  of a merge.

  The service talks to the region's REST console (opensim.console.url, default
  http://127.0.0.1:9000) the same way the local console scripts do. The two
  endpoints are unauthenticated, like every other route in this app, and they
  are a synchronous boundary: a successful response means the console commands
  finished, not merely that they were enqueued.

  Background:
    Given the scene folder at "target/test-oar" holds
      | name      |
      | lobby.tgz |
      | beach.tgz |
    And the region console accepts sessions and commands

  Scenario: Loading a scene merges it and records the objects it created
    When I POST "/ariadne/api/scene/load" with filename "lobby.tgz"
    Then the response status is 200
    And the response reports the number of objects merged
    And the region console received "load oar --merge <scene-folder>/lobby.tgz"
    And a ledger for "lobby.tgz" records every object UUID merged

  Scenario: Unloading a scene removes only the objects that load created
    Given "lobby.tgz" was loaded and its ledger holds two object UUIDs
    When I POST "/ariadne/api/scene/unload" with filename "lobby.tgz"
    Then the response status is 200
    And the response reports the number of objects deleted
    And the region console received "delete object id" for each ledgered UUID
    And the ledger for "lobby.tgz" is gone

  Scenario: Unloading a scene that has no ledger is a harmless no-op
    When I POST "/ariadne/api/scene/unload" with filename "never-loaded.tgz"
    Then the response status is 200
    And the response reports zero objects deleted

  Scenario: A scene must name a real file in the scene folder
    When I POST "/ariadne/api/scene/load" with filename "elsewhere.tgz"
    Then the response status is 422
    And the error says the scene file is not in the scene folder

  Scenario: A scene filename is resolved only inside the scene folder
    When I POST "/ariadne/api/scene/load" with filename "../secret.tgz"
    Then the response status is 422
    And the region console received no command
