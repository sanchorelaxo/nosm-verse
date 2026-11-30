@v1 @ui @engine
Feature: Counters and link conditions
  Counters turn a tree into a scored scenario. A node can change a counter,
  a link can require a counter value to be offered, and a counter can be
  shown on the media page. Conditions are evaluated on the server when the
  node XML is built, because the in-world controller cannot evaluate them.

  Background:
    Given I am signed in as "ada@nosm.ca"
    And a map "chest-pain-101" exists with nodes 1, 2, 3 and 4
    And node 1 is the start node
    And node 1 links to node 2 labelled "Ask about radiation"
    And node 1 links to node 3 labelled "Give aspirin"

  Scenario: Create a counter
    When I create a counter named "aspirin_given" with start value 0 and out_of 1
    Then the response status is 201
    And the counter is visible on the media page

  Scenario: A counter name is unique within a map
    Given a counter "aspirin_given" exists
    When I create a second counter named "aspirin_given"
    Then the response status is 409

  Scenario: A node changes a counter when visited
    Given a counter "aspirin_given" exists with start value 0
    When I set node 2 to increment "aspirin_given" by 1 on visit
    Then the response status is 200
    And the counter effect is stored on node 2

  Scenario: A link requires a counter value
    Given a counter "aspirin_given" exists with start value 0
    When I set the condition on the "Give aspirin" link to "aspirin_given gt 0"
    Then the response status is 200
    And the link stays visible in the editor

  Scenario: A failing condition removes the option and renumbers the rest
    Given the "Give aspirin" link requires "aspirin_given gt 0"
    And the player has not given aspirin
    When the player arrives at node 1 in a new session
    Then the response contains one link numbered 1 with the id of "Ask about radiation"
    And the response contains no link with the id of "Give aspirin"

  Scenario: A satisfied condition offers the option
    Given the "Give aspirin" link requires "aspirin_given gt 0"
    And the player has given aspirin
    When the player arrives at node 1
    Then the response contains two links numbered 1 and 2

  Scenario: A link awards a score when chosen
    Given the "Give aspirin" link awards 5 points
    When the player chooses the "Give aspirin" link
    Then the session score increases by 5
    And the answer record stores link id, label, number and timestamp

  Scenario: A visible counter appears in the node XML
    Given a counter "aspirin_given" exists with start value 0, out_of 1 and visible true
    When the player arrives at node 1
    Then the response contains a counter element named "aspirin_given" with value 0 and out_of 1

  Scenario: A hidden counter is not sent
    Given a counter "internal_score" exists with visible false
    When the player arrives at node 1
    Then the response contains no counter element named "internal_score"

  Scenario: An unknown counter in a condition is refused
    When I set the condition on the "Ask about radiation" link to "not_a_counter gt 1"
    Then the response status is 422
    And the error says the counter is not in this map

  Scenario: An unsupported operator is refused
    When I set the condition on the "Ask about radiation" link to "aspirin_given contains 2"
    Then the response status is 422
    And the error lists the supported operators eq, ne, lt, lte, gt and gte
