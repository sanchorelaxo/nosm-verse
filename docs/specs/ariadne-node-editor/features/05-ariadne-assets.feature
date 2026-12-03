@v1 @ui @assets
Feature: Ariadne asset assignment
  This is the piece OLab4 never had. Every node may carry an ordered list
  of Ariadne assets. When the player arrives, the controller dispatches
  them in order: animations and sounds to the bracelet, objects and
  notecards to the player, media to the parcel screen. Order is part of the
  contract because the controller runs assets in the order it parses them.

  Background:
    Given I am signed in as "ada@nosm.ca"
    And a map "chest-pain-101" exists with nodes 1 and 2
    And the corpus type folders are
      | type          | family |
      | SLAnimation   | SL     |
      | SLSound       | SL     |
      | SLObject      | SL     |
      | SLNotecard    | SL     |
      | VPDImage      | VPD    |
      | VPDMedia      | VPD    |
    And the folder-less types are "VPDText", "Scene" and "Bundle"

  Scenario: Attach the first asset
    When I attach an asset to node 1 with
      | type  | SLAnimation |
      | name  | clutch_chest |
      | value | 2fb1c0d4-0a1e-4a6f-9d38-6c1f0b2e77a1 |
      | target | a1b2c3d4-1111-2222-3333-444455556666 |
    Then the response status is 201
    And the asset order is 1

  Scenario: Assets keep their authoring order
    Given node 1 has assets in order "clutch_chest", "moan_pain", "ecg_sound"
    When I move "ecg_sound" to first position
    Then the asset order is 1 "ecg_sound", 2 "clutch_chest", 3 "moan_pain"

  Scenario: An unknown asset type is refused
    When I attach an asset to node 1 with type "SLTeleport"
    Then the response status is 422
    And the error lists the valid asset types

  Scenario: A type folder with nothing to pick is not offered
    Given the corpus type folder "SLSound" holds no entries
    When I ask for the asset types
    Then the offered types are "SLAnimation", "SLNotecard", "SLObject", "VPDImage", "VPDMedia", "VPDText", "Scene", "Bundle"

  Scenario: The value is required
    When I attach an asset to node 1 with type "SLAnimation" and an empty value
    Then the response status is 422
    And the error says the value is required

  Scenario: SL assets require a target
    When I attach an asset to node 1 with type "SLAnimation" and an empty target
    Then the response status is 422
    And the error says SL assets require a target

  Scenario: VPD assets do not require a target
    When I attach an asset to node 1 with
      | type  | VPDText |
      | name  | OL      |
      | value | Mr Bell is pale and sweating. |
    Then the response status is 201

  Scenario: A node carries at most one media asset
    Given node 1 has a VPDImage asset "arrival.jpg"
    When I attach a second VPDMedia asset "intro.mp4" to node 1
    Then the response status is 422
    And the error says a node may carry only one screen media asset

  Scenario: A media asset sets the parcel media URL
    When I attach a VPDImage asset to node 1 with value "http://example.org/arrival.jpg"
    Then the response status is 201
    And the node preview shows "http://example.org/arrival.jpg" on the parcel screen

  Scenario: A node carries at most twelve assets
    Given node 1 has twelve assets
    When I attach a thirteenth asset to node 1
    Then the response status is 422
    And the error says a node may carry at most twelve assets

  Scenario: An asset name is bounded
    When I attach an asset to node 1 with a 65 character name
    Then the response status is 422
    And the error says the name may not exceed 64 characters

  Scenario: An asset value is bounded
    When I attach an asset to node 1 with a 1025 character value
    Then the response status is 422
    And the error says the value may not exceed 1024 characters

  Scenario: Removing an asset renumbers the rest
    Given node 1 has three assets in order
    When I remove the asset at order 2
    Then the remaining assets are ordered 1 and 2

  Scenario: Assets are copied with a duplicated map
    Given node 1 has assets "clutch_chest" and "moan_pain"
    When I duplicate the map
    Then the copied node 1 has assets "clutch_chest" and "moan_pain" in the same order
