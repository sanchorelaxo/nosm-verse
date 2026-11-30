@v1 @ui @security
Feature: Editor access control
  Only signed in staff may read or change a map, and only a publisher may
  make a revision live. The old backend had no auth and shipped a hard
  coded remote user and plaintext password; that must not come back.

  Background:
    Given the ariadne4j service is running with context path "/ariadne"
    And the following accounts exist
      | email             | role      |
      | ada@nosm.ca       | editor    |
      | grace@nosm.ca     | publisher |
      | visitor@nosm.ca   | reader    |

  Scenario: Anonymous visitor is sent to the sign in page
    Given no session cookie
    When I request "/ariadne/editor/maps"
    Then the response status is 302
    And the redirect location is "/ariadne/editor/login"

  Scenario: A signed in editor sees the map list
    Given I am signed in as "ada@nosm.ca"
    When I request "/ariadne/editor/maps"
    Then the response status is 200
    And the page lists every map the editor may read

  Scenario: A reader may read but not change a map
    Given I am signed in as "visitor@nosm.ca"
    And a map "chest-pain-101" exists
    When I request "PATCH /ariadne/editor/maps/chest-pain-101" with body {"name":"Renamed"}
    Then the response status is 403
    And the map name is still unchanged

  Scenario: A reader may list and preview maps
    Given I am signed in as "visitor@nosm.ca"
    And a map "chest-pain-101" exists
    When I request "GET /ariadne/editor/maps"
    Then the response status is 200
    And the map list includes "chest-pain-101"

  Scenario: An editor may save a draft but not publish it
    Given I am signed in as "ada@nosm.ca"
    And a map "chest-pain-101" exists in status "draft"
    When I post to "/ariadne/editor/maps/chest-pain-101/publish"
    Then the response status is 403
    And the map status is still "draft"

  Scenario: A publisher may publish
    Given I am signed in as "grace@nosm.ca"
    And a draft map "chest-pain-101" exists with node 1 as start, 6 nodes, no validation errors
    When I post to "/ariadne/editor/maps/chest-pain-101/publish"
    Then the response status is 200
    And the map status is "published"

  Scenario: Only a publisher changes the current map
    Given I am signed in as "ada@nosm.ca"
    And a published map "chest-pain-101" exists
    When I post to "/ariadne/editor/maps/chest-pain-101/current"
    Then the response status is 403
    And the current map is unchanged

  Scenario: A publisher makes a published map current
    Given I am signed in as "grace@nosm.ca"
    And published maps "chest-pain-101" and "trauma-201" exist
    When I post to "/ariadne/editor/maps/trauma-201/current"
    Then the response status is 200
    And exactly one map is marked current
    And "trauma-201" is the current map

  Scenario: Sessions expire and cannot be reused for writes
    Given I am signed in as "ada@nosm.ca"
    And my session has expired
    When I request "PATCH /ariadne/editor/maps/chest-pain-101" with body {"name":"Renamed"}
    Then the response status is 401

  Scenario: The authoring API refuses cross origin writes
    Given the configured allowed origin is "http://127.0.0.1:8080"
    When a browser on origin "http://evil.example" sends "PATCH /ariadne/editor/maps/chest-pain-101"
    Then the response has no Access-Control-Allow-Origin header
    And the response status is 403

  Scenario: No credential is stored in the source tree
    Given the repository working tree
    Then no file under "VERSE/src/ariadne4j" contains a plaintext password literal
    And every external host, user and password is read from configuration or environment variables
