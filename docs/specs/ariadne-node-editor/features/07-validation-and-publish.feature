@v1 @ui @publish
Feature: Validation and publish
  Publishing takes a snapshot. The in-world runtime serves the published
  snapshot, never the draft, so an author editing a live scenario cannot
  change the tree under a player's feet. A player already standing in a
  session keeps the revision their session was started on.

  Background:
    Given I am signed in as "grace@nosm.ca"
    And a map "chest-pain-101" exists in status "draft"

  Scenario: Publish is blocked by a missing start node
    Given the map has 3 nodes and no start node
    When I request validation for the map
    Then the validation fails
    And the error is "no-start-node"

  Scenario: Publish is blocked by an unreachable node
    Given node 1 is the start node
    And node 4 has no incoming link and is not the start node
    When I request validation for the map
    Then the validation fails
    And the error is "unreachable-node" for node 4

  Scenario: Publish is blocked by a dead end that is not an end node
    Given node 2 has type "middle" and no outgoing links
    When I request validation for the map
    Then the validation fails
    And the error is "dead-end-node" for node 2

  Scenario: Publish is blocked by a display order gap
    Given node 1 has links numbered 1 and 3
    When I request validation for the map
    Then the validation fails
    And the error is "link-order-gap" for node 1

  Scenario: Publish is blocked by too many visible options
    Given node 1 has 10 visible links while the maximum is 9
    When I request validation for the map
    Then the validation fails
    And the error is "too-many-options" for node 1

  Scenario: Publish is blocked by text over the media page budget
    Given textImageMode is "off"
    And node 2 has text whose URL escaped form is 80 characters
    When I request validation for the map
    Then the validation fails
    And the error is "text-too-long" for node 2

  Scenario: Publish accepts long text when the image path is on
    Given textImageMode is "auto"
    And node 2 has text whose URL escaped form is 600 characters
    When I request validation for the map
    Then the validation passes
    And the map publishes node 2 with an image asset

  Scenario: Publish is blocked by a link to a missing node
    Given a link on node 1 points at node 99 which does not exist
    When I request validation for the map
    Then the validation fails
    And the error is "missing-target" for node 1

  Scenario: Validation reports every error at once
    Given a start node is missing
    And node 4 is unreachable
    And node 2 is a dead end
    When I request validation for the map
    Then the validation reports 3 errors
    And each error names the node it applies to

  Scenario: The canvas marks invalid nodes
    Given validation reports an error for node 2
    When I open the map in the editor
    Then node 2 is marked invalid
    And the error text is shown when node 2 is selected

  Scenario: A valid map publishes
    Given the map has a start node, 6 nodes, every option numbered 1 to its count, no validation errors
    When I publish the map
    Then the response status is 200
    And the map status is "published"
    And the published revision is 2
    And the published snapshot contains 6 nodes

  Scenario: Editing after publish does not change the runtime
    Given map "chest-pain-101" is published at revision 2
    When I change node 1 text to "Edited after publish"
    Then the draft shows "Edited after publish"
    And the runtime XML for node 1 still shows the revision 2 text

  Scenario: Publishing again creates a new revision
    Given map "chest-pain-101" is published at revision 2
    When I publish the map again
    Then the published revision is 3

  Scenario: A live session keeps its revision
    Given the player started a session on revision 2
    And the map is published at revision 3
    When the player requests the next node
    Then the request is served from revision 2
    And the response header "X-Ariadne-Revision" is "2"

  Scenario: A new session uses the newest revision
    Given the map is published at revision 3
    When a new player starts a session
    Then the session records revision 3

  Scenario: Roll back to a previous revision
    Given the map has published revisions 2 and 3
    When I roll back to revision 2
    Then the map status is "published"
    And the live revision is 2
    And a new session records revision 2

  Scenario: Unpublish removes the map from the runtime
    Given map "chest-pain-101" is published
    When I unpublish the map
    Then the map status is "draft"
    And GET "ariadne/api/map/chest-pain-101/node/1" returns 404
    And existing sessions may still finish on their pinned revision

  Scenario: Publishing a map does not make it current
    Given published map "chest-pain-101" is current
    And draft map "trauma-201" is valid
    When I publish "trauma-201"
    Then the current map is still "chest-pain-101"
    And GET "ariadne/api/node/1" still resolves against "chest-pain-101"

  Scenario: The world serves only one map at a time
    Given "chest-pain-101" is current
    And "trauma-201" is published but not current
    When I GET "ariadne/api/map/trauma-201/node/1"
    Then the response status is 200
    And the session is created on "trauma-201"
    And GET "ariadne/api/node/1" still resolves against "chest-pain-101"
