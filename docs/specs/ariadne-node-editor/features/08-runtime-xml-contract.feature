@v1 @api @contract
Feature: Runtime node XML contract
  The in-world controller is not going to change to please the editor. It
  parses child elements for assets, label and ref attributes for links, and
  plain text for content. The counts below are what tells the controller how
  many option prims to rez, so they are contract, not commentary.

  Background:
    Given a published map "chest-pain-101" serves node 12
    And node 12 has content "Mr Bell is pale and sweating."
    And node 12 has one SLAnimation asset "clutch_chest"
    And node 12 has three links "Ask about radiation" to node 13, "Start oxygen" to node 14 and "Order ECG" to node 15

  Scenario: The response is XML with a node root
    When I GET "ariadne/api/map/chest-pain-101/node/12?sessionId=9f2c41"
    Then the response status is 200
    And the content type is "application/xml;charset=UTF-8"
    And the document root element is "node"
    And the root element has attribute id "12"

  Scenario: The links element declares the option count
    When I GET the node
    Then the links element has attribute count "3"
    And the links element has attribute max "9"

  Scenario: Each link carries an id, a display number and a target ref
    When I GET the node
    Then the response contains a link element with number "1" and ref "13" and label "Ask about radiation"
    And every link element has a numeric id attribute

  Scenario: Link ids are distinct and stable across requests
    When I GET the node twice
    Then each link id is the same in both responses
    And no two links share an id

  Scenario: Links appear in ascending display order
    When I GET the node
    Then the link numbers are 1, 2, 3 in document order

  Scenario: Assets are child elements in authoring order
    When I GET the node
    Then the response contains an asset element with child elements id, type, name, value and target
    And the asset id is "1"
    And the asset type is "SLAnimation"
    And the asset name is "clutch_chest"
    And the asset target is the player key

  Scenario: The session id is echoed twice for compatibility
    When I GET the node with sessionId "9f2c41"
    Then the response contains a session element with id "9f2c41" and type "OL"
    And the response contains a sessionId element with text "9f2c41"

  Scenario: Special characters are escaped
    Given node 12 content is "BP < 90 & falling \"fast\""
    When I GET the node
    Then the content element text is unescaped "BP < 90 & falling \"fast\""
    And the raw response contains "&lt;" and "&amp;"

  Scenario: No option elements are emitted when links exist
    When I GET the node
    Then the response contains no option element
    And the response contains no questions element
    And the controller falls back to link labels, not option text

  Scenario: A missing node returns an XML error
    When I GET "ariadne/api/map/chest-pain-101/node/999"
    Then the response status is 404
    And the document root element is "error"
    And the error code is "404"
    And the error text is "node not found"

  Scenario: An unpublished map is not served
    Given map "trauma-201" exists in status "draft"
    When I GET "ariadne/api/map/trauma-201/node/1"
    Then the response status is 404
    And the error text is "map not found"

  Scenario: The legacy node path resolves against the current map
    Given "chest-pain-101" is the current map
    When I GET "ariadne/api/node/12"
    Then the response status is 200
    And the response is identical to the map scoped response for node 12

  Scenario: A conditional link is omitted and the rest are renumbered
    Given the link "Ask about radiation" requires "aspirin_given gt 0"
    And the player has not given aspirin
    When I GET the node
    Then the links element has count "2"
    And the first link still has its original id but display number "1"

  Scenario: An end node declares itself terminal and asks for no prims
    Given node 28 is an end node
    When I GET "ariadne/api/map/chest-pain-101/node/28"
    Then the root element has attribute terminal "true"
    And the links element has count "0"
    And the links element has no link children

  Scenario: The response fits one HTTP request
    When I GET the node
    Then the response is smaller than 64 kilobytes
    And the response is returned in under 500 milliseconds at the 95th percentile in the load test
