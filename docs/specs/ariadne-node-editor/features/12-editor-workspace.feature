@v1 @ui
Feature: Editor workspace
  The author works on a graph, not a form. The workspace has to make the
  in-world result obvious: which number is on which prim, what the media
  page will show, and what will be dispatched when the player arrives.

  Background:
    Given I am signed in as "ada@nosm.ca"
    And a map "chest-pain-101" exists with 3 nodes and 3 links

  Scenario: The graph shows nodes and options
    When I open the map
    Then I see 3 nodes positioned by their stored x and y
    And each link is drawn from its source to its target
    And each link shows its display number and its id

  Scenario: Create a link by dragging from a node handle
    When I drag from node 1 to node 2
    Then a link is created from node 1 to node 2
    And the editor asks for a label before saving

  Scenario: The outline lists nodes in id order
    When I open the outline panel
    Then the nodes appear in ascending id order
    And filtering by "oxygen" narrows the list to nodes whose title or text matches

  Scenario: Preview the in-world screen for a node
    Given node 1 has text and 2 links
    When I open the preview for node 1
    Then the preview shows the text truncated to the same 67 escaped characters the controller uses
    And the preview shows "1. <label>" and "2. <label>"
    And the preview shows 2 option prims, matching the option count
    And the preview shows the dispatched assets in order

  Scenario: Unsaved changes are not lost silently
    Given I have unsaved changes on node 2
    When I try to open another map
    Then the editor asks whether to save, discard or cancel

  Scenario: A save conflict is shown in place
    Given another author changed node 2 after I loaded it
    When I save node 2
    Then the editor shows a conflict banner on node 2
    And offers to reload the node or overwrite it

  Scenario: Export the map as JSON
    When I export "chest-pain-101"
    Then the response is a JSON document with nodes, links, counters and assets
    And importing that document into an empty instance produces the same graph

  Scenario: The editor is served by the existing Spring application
    When I GET "ariadne/editor/"
    Then the response status is 200
    And the assets are served from "VERSE/src/ariadne/server/"
    And no second web server or port is required

  Scenario: The editor works without a build step in the deployed tree
    Given the editor bundle has been built
    When the Spring application starts
    Then the bundle is served from the static location
    And a missing index file produces a clear startup warning
