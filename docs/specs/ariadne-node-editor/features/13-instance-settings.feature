@v1 @ui @settings
Feature: Instance settings
  The runtime knobs that used to live only in the controller notecard are
  managed in one settings page. The page stores them per instance, never per
  map, and the controller reads the same values over HTTP at startup. Key
  names are the controller config keys, so `config_load` in controller.lsl
  keeps working and an operator can still export a card for offline use.
  Rendering rules that are baked into LSL, such as the 67 character media
  page budget, are shown read only because changing them needs a controller
  build, not a setting. Rendering done by the server, such as the image that
  carries long node text, is a setting.

  Background:
    Given I am signed in as "grace@nosm.ca"
    And the instance is configured with the documented defaults

  Scenario: The settings page lists the effective values
    When I open "/ariadne/editor/settings"
    Then the page lists these settings
      | key            | value |
      | gShowNodeLabel | FALSE |
      | gShowHUD       | TRUE  |
      | gShowObjects   | TRUE  |
      | gShowSession   | TRUE  |
      | gQuickOption   | FALSE |
      | gQuickStart    | FALSE |
      | maxOptions     | 9     |

  Scenario: Only a publisher changes a setting
    Given I am signed in as "ada@nosm.ca"
    When I post "gQuickOption" with value "TRUE"
    Then the response status is 403
    And gQuickOption is still "FALSE"

  Scenario: A reader cannot read the settings
    Given I am signed in as "visitor@nosm.ca"
    When I GET "/ariadne/editor/settings"
    Then the response status is 403

  Scenario: A boolean setting accepts TRUE or FALSE
    When I post "gQuickOption" with value "TRUE"
    Then gQuickOption is "TRUE"
    And the audit log has one entry for "gQuickOption"

  Scenario: A boolean setting rejects other values
    When I post "gQuickOption" with value "yes"
    Then the response status is 422
    And the error says the value must be TRUE or FALSE
    And gQuickOption is still "FALSE"

  Scenario: The option cap has a hard range
    When I post "maxOptions" with value "0"
    Then the response status is 422
    And the error says maxOptions must be between 1 and 20

  Scenario: The option cap becomes the max attribute
    Given map "chest-pain-101" is published with node 12
    When I post "maxOptions" with value "12"
    Then GET "ariadne/api/map/chest-pain-101/node/12" returns links with max "12"

  Scenario: Lowering the cap below a live node is refused
    Given map "chest-pain-101" is published and node 30 has 7 visible links
    When I post "maxOptions" with value "5"
    Then the response status is 409
    And the error lists "chest-pain-101 node 30 has 7 links"
    And maxOptions is still "9"

  Scenario: Settings are instance wide
    When I post to "/ariadne/editor/maps/chest-pain-101/settings/gQuickOption" with value "TRUE"
    Then the response status is 404
    And gQuickOption is still "FALSE"

  Scenario: The service password is write only
    When I post "gServicePwd" with value "rotated-secret"
    Then the response status is 200
    And GET "/ariadne/editor/settings" shows "gServicePwd" as "***"

  Scenario: The exported config card omits the secret
    Given gQuickOption is "TRUE"
    When I GET "/ariadne/editor/settings/card"
    Then the body contains the line "gQuickOption=TRUE"
    And the body contains no value for "gServicePwd"

  Scenario: The controller reads settings over HTTP
    Given gQuickOption is "TRUE" and maxOptions is "12"
    When the controller fetches "ariadne/api/settings"
    Then the response contains setting "gQuickOption" value "TRUE"
    And the response contains setting "maxOptions" value "12"
    And the response contains no "gServicePwd" value

  Scenario: Unknown keys are refused
    When I post "gNotAKey" with value "1"
    Then the response status is 404
    And the error says the key is not a known setting

  Scenario: The session lifetime change affects new sessions only
    Given session "9f2c41" was created with a 60 minute lifetime
    When I post "sessionTtlMinutes" with value "120"
    Then session "9f2c41" keeps its 60 minute expiry
    And a session created now expires after 120 minutes

  Scenario: The text budget is read only
    When I open "/ariadne/editor/settings"
    Then the page shows "textBudget" as 67 with source "controller.lsl:862"
    And posting "textBudget" with value "120" returns 405

  Scenario: The image render width is selectable
    When I post "textImageWidth" with value "2048"
    Then the response status is 200
    And GET "/ariadne/editor/settings" shows "textImageWidth" as "2048"

  Scenario: The image render width is bounded
    When I post "textImageWidth" with value "4096"
    Then the response status is 422
    And the error says textImageWidth must be 512, 1024 or 2048
    And textImageWidth is still "1024"

  Scenario: The type scale presets are a closed set
    When I post "textImageScale" with value "huge"
    Then the response status is 422
    And the error says textImageScale must be small, medium or large

  Scenario: The image mode is a closed set
    When I post "textImageMode" with value "sometimes"
    Then the response status is 422
    And the error says textImageMode must be off, auto or always

  Scenario: Page dwell time has a floor
    When I post "textImageSeconds" with value "1"
    Then the response status is 422
    And the error says textImageSeconds must be between 3 and 30

  Scenario: Page dwell time accepts a value in range
    When I post "textImageSeconds" with value "8"
    Then textImageSeconds is "8"

  Scenario: The media base URL rejects a loopback host
    When I post "mediaBaseUrl" with value "http://127.0.0.1:8080/ariadne"
    Then the response status is 422
    And the error says the player cannot reach 127.0.0.1

  Scenario: The media base URL accepts a reachable host
    When I post "mediaBaseUrl" with value "http://100.64.12.7:8080/ariadne"
    Then mediaBaseUrl is "http://100.64.12.7:8080/ariadne"

  Scenario: A render setting never rewrites a published revision
    Given map "chest-pain-101" is published and node 12 is served as an image
    And GET "ariadne/api/map/chest-pain-101/node/12" carries an image asset
    When I post "textImageWidth" with value "2048"
    Then the image asset for node 12 is unchanged
    And a new revision rendered now uses width 2048

  Scenario: Reset to defaults
    Given gQuickOption is "TRUE" and maxOptions is "12"
    When I reset the settings to their defaults
    Then gQuickOption is "FALSE"
    And maxOptions is "9"
    And the reset is recorded in the audit log
