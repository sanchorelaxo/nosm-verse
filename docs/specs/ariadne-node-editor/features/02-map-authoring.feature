@v1 @ui
Feature: Map authoring
  A map is one decision tree, called a case in the old vocabulary. An
  author creates it, names it, points it at a start node, and works on it
  as a draft until a publisher makes a revision live.

  Background:
    Given I am signed in as "ada@nosm.ca"

  Scenario: Create a map
    When I create a map with
      | name      | Chest pain 101 |
      | abstract  | Rural ED triage scenario |
    Then the response status is 201
    And the map has slug "chest-pain-101"
    And the map status is "draft"
    And the map revision is 1
    And the map has no start node yet

  Scenario: Slugs are unique
    Given a map "chest-pain-101" exists
    When I create a map named "Chest pain 101"
    Then the response status is 409
    And the error names the existing slug

  Scenario: Rename a map without changing its slug
    Given a map "chest-pain-101" exists named "Chest pain 101"
    When I rename the map to "Chest pain triage"
    Then the response status is 200
    And the map name is "Chest pain triage"
    And the map slug is still "chest-pain-101"

  Scenario: Archive a map
    Given a published map "chest-pain-101" exists
    When I archive the map
    Then the map status is "archived"
    And the map is not listed in the map list
    And GET "ariadne/api/map/chest-pain-101/node/1" returns 404

  Scenario: Archiving the current map requires choosing a successor first
    Given "chest-pain-101" is the current map
    When I archive "chest-pain-101"
    Then the response status is 409
    And the error says another map must be made current first

  Scenario: Duplicate a map as a new draft
    Given a published map "chest-pain-101" with 6 nodes, 7 links and 3 assets exists
    When I duplicate the map as "Chest pain 101 copy"
    Then the new map has slug "chest-pain-101-copy"
    And the new map status is "draft"
    And the new map has 6 nodes, 7 links and 3 assets
    And every new node and link id differs from the source map
    And the source map is unchanged

  Scenario: Filter the map list
    Given the maps "chest-pain-101", "trauma-201" and "paeds-301" exist
    And "trauma-201" is published
    When I list maps with status "published" and search "trauma"
    Then the result contains only "trauma-201"

  Scenario: The start node must belong to the map
    Given a map "chest-pain-101" exists
    And a map "trauma-201" exists with node 7
    When I set the start node of "chest-pain-101" to 7
    Then the response status is 422
    And the error says the node is not in this map

  Scenario: Set an existing node as the start node
    Given a map "chest-pain-101" exists with node 1 and node 4
    When I set the start node of "chest-pain-101" to 4
    Then the response status is 200
    And the map start node is 4
