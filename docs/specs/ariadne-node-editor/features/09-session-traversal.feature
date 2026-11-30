@v1 @api @engine
Feature: Session traversal
  A session is one player walking the tree. It pins a map and a revision,
  holds counters and answers, and expires after one hour. Selection is server
  side: the tree decides whether an answer is legal, not the prim that sent it.

  Background:
    Given a published map "chest-pain-101" at revision 2
    And node 1 is the start node with a link to node 2 and a link to node 3

  Scenario: Start a session
    When I post to "ariadne/api/map/chest-pain-101/session" with playerKey "a1b2c3d4"
    Then the response status is 201
    And the response contains a sessionId
    And the session node is 1
    And the session revision is 2

  Scenario: Resuming with the same session id does not restart
    Given a session "9f2c41" is at node 2
    When I GET "ariadne/api/map/chest-pain-101/node/2?sessionId=9f2c41"
    Then the response status is 200
    And the session node is still 2
    And no new session is created

  Scenario: An unknown session id starts a fresh session
    When I GET "ariadne/api/map/chest-pain-101/node/1?sessionId=not-a-session"
    Then the response status is 200
    And a new session is created at node 1

  Scenario: Select a link by id and advance
    Given a session "9f2c41" is at node 1
    When I select link "58", the "Start oxygen" link of node 1
    Then the response status is 200
    And the response is the node XML for node 3
    And the session node is 3
    And the answer record stores node 1, link 58, number 2, label "Start oxygen" and a timestamp

  Scenario: Select by display number for chat commands
    Given a session "9f2c41" is at node 1
    When I select number 2
    Then the response status is 200
    And the session node is 3

  Scenario: A number outside the current count is refused
    Given a session "9f2c41" is at node 1, which offers 2 options
    When I select number 5
    Then the response status is 422
    And the error is "no-such-number"
    And the session node is still 1

  Scenario: A link id from another node is refused
    Given a session "9f2c41" is at node 1
    When I select link "77", which belongs to node 4
    Then the response status is 409
    And the error is "option-not-available"
    And the session node is still 1

  Scenario: Choosing an option whose condition now fails is refused
    Given the "Start oxygen" link requires "aspirin_given gt 0"
    And the session has not given aspirin
    When I select that link
    Then the response status is 409
    And the error is "option-not-available"
    And the session node is still 1

  Scenario: An answer token from the previous node is stale
    Given a session "9f2c41" is now at node 2
    When the controller forwards the token "1:57" left over from node 1
    Then the response status is 409
    And the error is "stale-answer"
    And the session node is still 2

  Scenario: Select is idempotent under retry
    Given a session "9f2c41" is at node 1
    When I select link 57 twice with the same idempotency key
    Then the first response moves the session to node 2
    And the second response returns the same node XML
    And exactly one answer record exists for that selection

  Scenario: Go back along a real link
    Given the session trail is node 1 then node 2
    And node 2 links to node 1
    When I go back
    Then the session node is 1
    And the trail records a back step

  Scenario: Go back is refused with no return link
    Given the session trail is node 1 then node 2
    And node 2 has no link to node 1
    When I go back
    Then the response status is 409
    And the error is "no-return-link"

  Scenario: A session expires after one hour
    Given a session "9f2c41" was created 61 minutes ago
    When I GET "ariadne/api/map/chest-pain-101/node/2?sessionId=9f2c41"
    Then a new session is created at node 1
    And the response sessionId differs from "9f2c41"

  Scenario: Two players do not share state
    Given two sessions on the same map
    When the first player selects her first link and the second player his second link
    Then the first session node is 2
    And the second session node is 3
    And their counters are independent

  Scenario: An end node ends the walk
    Given the session is at end node 28
    Then the response contains no link elements
    And the response contains terminal "true"
    And selecting any link returns 422 "terminal-node"

  Scenario: An in-flight session survives a change of current map
    Given a session "9f2c41" started on revision 2 of "chest-pain-101"
    And revision 3 is published and "trauma-201" becomes the current map
    When I GET "ariadne/api/map/chest-pain-101/node/2?sessionId=9f2c41"
    Then the response status is 200
    And the response is built from revision 2
    And the session revision is still 2

  Scenario: The session state is readable for reporting
    Given a session "9f2c41" has visited 3 nodes and answered 2 options
    When I GET "ariadne/api/map/chest-pain-101/session/9f2c41/state"
    Then the response is JSON
    And it contains the trail, counters, score and revision 2
