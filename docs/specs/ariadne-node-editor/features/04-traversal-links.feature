@v1 @ui
Feature: Traversal links
  A link is one option the player can pick, and the set of links on a node is
  the set of prims the controller rezzed for that node. Identity and display
  are separate: the link id never changes, the display number is assigned
  1..count on every response. Authors see contiguous numbers, so a gap is a
  bug in the editor, not a fact of life.

  Background:
    Given I am signed in as "ada@nosm.ca"
    And a map "chest-pain-101" exists with nodes 1, 2, 3 and 4
    And node 1 is the start node

  Scenario: Add the first option
    When I add a link from node 1 to node 2 labelled "Ask about radiation"
    Then the response status is 201
    And the link has a new id and display number 1
    And the link is visible

  Scenario: Add a second option
    Given node 1 links to node 2 at display number 1
    When I add a link from node 1 to node 3 labelled "Start oxygen"
    Then the new link has display number 2

  Scenario: Reorder options
    Given node 1 has links "Ask about radiation", "Start oxygen" and "Order ECG"
    When I move "Order ECG" to first position
    Then the display numbers become 1 "Order ECG", 2 "Ask about radiation", 3 "Start oxygen"
    And every link keeps its id

  Scenario: An option label is required
    When I add a link from node 1 to node 2 with label ""
    Then the response status is 422
    And the error says the label is required

  Scenario: An option label is bounded
    When I add a link from node 1 to node 2 with a 61 character label
    Then the response status is 422
    And the error says the label may not exceed 60 characters

  Scenario: An option cannot point at its own node
    When I add a link from node 1 to node 1 labelled "Stay here"
    Then the response status is 422
    And the error says a link may not target its own node

  Scenario: An option cannot point at a node in another map
    Given a map "trauma-201" exists with node 7
    When I add a link from node 1 to node 7 labelled "Wrong map"
    Then the response status is 422
    And the error says the target node is not in this map

  Scenario: Two options may lead to the same node
    Given node 1 links to node 3 labelled "Start oxygen"
    When I add a link from node 1 to node 3 labelled "Give oxygen now"
    Then the response status is 201
    And node 1 has two visible links to node 3

  Scenario: Duplicate labels on one node are flagged
    Given node 1 links to node 2 labelled "Continue"
    When I add a link from node 1 to node 3 labelled "Continue"
    Then the response status is 201
    And the map has warning "duplicate-link-label" for node 1

  Scenario: A link beyond the option cap is refused
    Given node 1 already has 9 visible links, the configured maximum
    When I add a tenth visible link from node 1
    Then the response status is 422
    And the error says a node may offer at most 9 options

  Scenario: A hidden link does not count toward the cap
    Given node 1 has 9 visible links
    When I add a hidden link from node 1 to node 2
    Then the response status is 201
    And node 1 still has 9 visible links

  Scenario: An end node refuses outgoing options
    Given node 4 has type "end"
    When I add a link from node 4 to node 2 labelled "Continue"
    Then the response status is 422
    And the error says an end node has no outgoing links

  Scenario: Deleting a link renumbers the rest
    Given node 1 has three links "Ask about radiation", "Start oxygen" and "Order ECG"
    When I delete the link "Start oxygen"
    Then the remaining links are numbered 1 "Ask about radiation" and 2 "Order ECG"
    And the other two links keep their ids

  Scenario: A link id is never reused inside a map
    Given node 1 has three links
    When I delete the second link and add another link from node 1
    Then the new link receives an id greater than every id previously used in the map
