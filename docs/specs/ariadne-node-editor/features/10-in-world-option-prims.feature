@v1 @lsl @inworld
Feature: In-world option prims
  The controller no longer relies on a fixed set of six pre-bound prims. On
  every node load it reads the option count from the node response, removes
  the previous prims, rezzes exactly that many, and gives each one a distinct
  answer token. The number painted on a prim matches the number on the media
  page, because both are generated from the same response.

  Background:
    Given the controller listens on channel 687686
    And the node API base is "http://127.0.0.1:8080/ariadne"
    And the answer prim object is "ariadne_answer_prim"

  Scenario: The controller reads count and link ids from the response
    Given node 12 is served with 3 links whose ids are 57, 58 and 61
    When the controller parses the response
    Then it reads count "3" from the links element
    And it reads each link id and each link number
    And it uses the number only for display, never for selection

  Scenario: Three options rez three prims
    Given node 12 is served with 3 links
    When the controller loads node 12
    Then it rezzes exactly 3 prims
    And the prims are numbered 1, 2 and 3

  Scenario: The prim count comes from the response
    Given node 12 is served with count "5"
    When the controller loads node 12
    Then it rezzes exactly 5 prims
    And it does not assume a fixed set of six

  Scenario: Each prim carries one distinct answer token
    Given node 12 is served with 3 links with ids 57, 58 and 61
    When the controller loads node 12
    Then the three prims carry "12:57", "12:58" and "12:61"
    And no two prims carry the same token

  Scenario: A single option rezzes a single prim
    Given node 9 is served with 1 link
    When the controller loads node 9
    Then it rezzes exactly 1 prim
    And the prim is numbered 1

  Scenario: Quick option answers a single option when enabled
    Given the instance setting "gQuickOption" is "TRUE"
    And node 9 is served with 1 link
    When the controller loads node 9
    Then it rezzes 1 prim
    And it posts select for that link after the text is shown

  Scenario: Quick option off waits for a touch
    Given the instance setting "gQuickOption" is "FALSE"
    And node 9 is served with 1 link
    When the controller loads node 9
    Then it rezzes 1 prim
    And it posts no select request until prim 1 is touched

  Scenario: An end node rezzes nothing and clears the old set
    Given the controller is showing node 12 with 3 prims
    When it loads end node 28 with count "0"
    Then it despawns all 3 prims
    And it rezzes no prim

  Scenario: More than six options are supported
    Given node 30 is served with 7 links
    When the controller loads node 30
    Then it rezzes 7 prims numbered 1 to 7
    And the media page lists 7 numbered labels

  Scenario: Prim numbers match the media page numbers
    Given node 12 is served with links "Ask about radiation", "Start oxygen" and "Order ECG"
    When the controller loads node 12
    Then the media page shows "2. Start oxygen"
    And prim 2 carries the token of the "Start oxygen" link

  Scenario: Touching a prim answers with its token
    Given prim 2 carries "12:58"
    And session "9f2c41" is at node 12
    When an avatar touches prim 2
    Then the controller posts select with linkId 58 for that session
    And the session advances to node 14

  Scenario: A leftover prim from the previous node is ignored
    Given node 1 prim 2 carried "1:57"
    And the session has moved to node 2
    When an avatar touches that leftover prim
    Then the controller sends no select request
    And it reports "stale-answer" on channel 687686

  Scenario: The previous set is removed before the new set is rezzed
    Given the controller is showing node 1 with 2 prims
    When it loads node 2 with 3 options
    Then all old prims are despawned before the first new prim is rezzed
    And no two live prims share a number at any moment

  Scenario: A failed rez blocks selection
    Given the simulator allows only 2 of the 3 requested rezzes
    When the controller loads a node with 3 options
    Then it reports "option-prims-incomplete"
    And it refuses to forward an answer until all prims exist

  Scenario: Prims are placed deterministically
    Given the layout anchor is "128, 64, 24"
    When the controller rezzes 4 prims
    Then prim i sits at anchor x plus 0.5 times i minus 1 metres
    And every prim faces the parcel media screen

  Scenario: Prims are removed when the session ends
    Given the controller is showing a node with 4 prims
    When the session is reset or expires
    Then all option prims are despawned

  Scenario: The controller never rezzes past the configured maximum
    Given a response declares count "12" while max is "9"
    When the controller receives it
    Then it rezzes no prims
    And it reports "option-count-invalid"
