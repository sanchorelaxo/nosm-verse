@v1 @ui
Feature: Node authoring
  A node is one decision point. It carries the text and media the player
  sees, and it is either the start, a middle step, or an end. Node ids are
  integers unique inside their map because the in-world controller and the
  XML contract both address nodes by integer id.

  Background:
    Given I am signed in as "ada@nosm.ca"
    And a map "chest-pain-101" exists in status "draft"
    And the map has no nodes

  Scenario: Create the first node
    When I create a node with
      | title | Arrival           |
      | text  | Mr Bell, 58, clutching his chest. |
      | type  | start             |
      | x     | 120               |
      | y     | 80                |
    Then the response status is 201
    And the node id is 1
    And the node type is "start"
    And the map start node is 1

  Scenario: Node ids are per map, not global
    Given a map "trauma-201" exists with node 1, node 2 and node 3
    When I create a node in "chest-pain-101"
    Then the node id is 1

  Scenario: Edit node text in the draft
    Given node 1 exists with text "Mr Bell, 58."
    When I change the text to "Mr Bell, 58, clutching his chest."
    Then the response status is 200
    And the stored text is "Mr Bell, 58, clutching his chest."
    And the node updated_at is later than before

  Scenario: Node text that would be truncated is refused
    Given textImageMode is "off"
    And node 1 exists
    When I set the node text to a value whose URL escaped form is 68 characters
    Then the response status is 422
    And the error says the text exceeds the 67 character media page budget
    And the stored text is unchanged

  Scenario: Long text is accepted when the image path is on
    Given textImageMode is "auto"
    And node 1 exists
    When I set the node text to a value whose URL escaped form is 240 characters
    Then the response status is 200
    And the editor shows "long text, rendered as 1 image page"

  Scenario: Node text that fits the media page is accepted
    Given node 1 exists
    When I set the node text to a value whose URL escaped form is 67 characters
    Then the response status is 200
    And the editor shows the escaped length as 67 of 67

  Scenario: A node cannot be both start and end
    Given node 1 is the start node
    When I change node 1 type to "end"
    Then the response status is 422
    And the error says the start node cannot be an end node

  Scenario: Mark a middle node as an end node
    Given node 3 exists with type "middle"
    When I change node 3 type to "end"
    Then the response status is 200
    And node 3 accepts no new outgoing links

  Scenario: Move a node on the canvas
    Given node 2 exists at position 200,140
    When I move node 2 to 260,180
    Then the response status is 200
    And node 2 has x 260 and y 180
    And the position change does not create a new revision

  Scenario: Delete a node that other nodes point at
    Given node 2 exists
    And node 1 links to node 2
    When I delete node 2 without confirming
    Then the response status is 409
    And the response lists node 1 as a source of a link to node 2

  Scenario: Delete a node after confirmation
    Given node 1 links to node 2
    When I delete node 2 with confirmation
    Then the response status is 200
    And node 2 no longer exists
    And the link from node 1 to node 2 no longer exists
    And any assets bound to node 2 no longer exist

  Scenario: Deleting the start node is refused while other nodes exist
    Given node 1 is the start node
    And node 2 exists
    When I delete node 1
    Then the response status is 422
    And the error says a new start node must be chosen first

  Scenario: Concurrent edits are detected
    Given node 1 exists at map revision 4
    And another author saved node 1 after I loaded it
    When I save node 1 with revision 4
    Then the response status is 409
    And the error says the node changed since it was loaded

  Scenario: A node can be visited at most once
    Given node 2 exists
    When I set visit_once on node 2
    Then the response status is 200
    And the runtime omits node 2 from the links of nodes already visited in this session when a path would return to it
