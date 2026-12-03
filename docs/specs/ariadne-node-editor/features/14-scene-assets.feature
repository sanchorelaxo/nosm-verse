@v1 @api @assets @settings @engine
Feature: Scene assets and the OAR size cap
  A scene is an OpenSimulator region snapshot (an OAR) the Holodeck loads in
  world, the closest thing to the original ariadne4j Horizons Holodeck. It is
  the eighth asset type: its value is an OAR file name and, like a VPD asset,
  it needs no in world target, because the scene loads on the region, not on an
  object. Operators keep their region snapshots in one folder named by the
  ARIADNE_OAR_DIR environment variable (here /home/rjodouin/Downloads/OPENSIM_ASSETS/OARS), and
  the size of any scene is capped by the oarMaxMb instance setting, default 80.
  Each archive has a matching preview image in the images/ subfolder, shown in
  the editor's scene picker.

  Background:
    Given I am signed in as "ada@nosm.ca"
    And a map "chest-pain-101" exists with nodes 1 and 2
    And the assetTypes collection contains at least
      | type        | family |
      | SLAnimation | SL     |
      | SLSound     | SL     |
      | SLObject    | SL     |
      | SLNotecard  | SL     |
      | VPDText     | VPD    |
      | VPDImage    | VPD    |
      | VPDMedia    | VPD    |
      | Scene       | Scene  |
    And oarMaxMb is "80"
    And the scene folder at "target/test-oar" holds
      | name      | size     |
      | lobby.tgz | 1048576  |
      | big.tgz   | 6291456  |
      | huge.tgz  | 88080384 |
    And each scene has a preview image beside it

  Scenario: Scene is a valid asset type
    When I attach an asset to node 1 with
      | type  | Scene     |
      | name  | lobby     |
      | value | lobby.tgz |
    Then the response status is 201

  Scenario: A scene asset needs no target
    When I attach an asset to node 1 with
      | type  | Scene     |
      | name  | lobby     |
      | value | lobby.tgz |
    Then the returned asset has no target

  Scenario: The scene list reports every oar filtered by the cap
    When I GET "/ariadne/api/authoring/scene-files"
    Then the response lists "lobby.tgz" as allowed
    And the response lists "big.tgz" as allowed
    And the response lists "huge.tgz" as not allowed
    And the response carries maxMb "80"
    And "lobby.tgz" carries a preview image

  Scenario: A scene must name a file in the scene folder
    When I attach an asset to node 1 with type "Scene" and value "nowhere.tgz"
    Then the response status is 422
    And the error says the scene file is not in the scene folder

  Scenario: A scene over the cap is refused
    When I attach an asset to node 1 with type "Scene" and value "huge.tgz"
    Then the response status is 422
    And the error says the scene exceeds the 80 MB cap

  Scenario: The oar cap defaults to eighty and rejects zero
    When I post "oarMaxMb" with value "0"
    Then the response status is 422
    And the error says oarMaxMb must be between 1 and 10240
    And oarMaxMb is still "80"

  Scenario: Raising the cap admits a bigger scene
    Given oarMaxMb is "90"
    When I attach an asset to node 1 with type "Scene" and value "huge.tgz"
    Then the response status is 201

  Scenario: Lowering the cap refuses a mid-size scene
    Given oarMaxMb is "5"
    When I attach an asset to node 1 with type "Scene" and value "big.tgz"
    Then the response status is 422
    And the error says the scene exceeds the 5 MB cap
