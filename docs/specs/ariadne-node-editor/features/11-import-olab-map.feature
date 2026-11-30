@v1 @import
Feature: Import an existing OLab map
  Nobody wants to retype 2009 content. Import is a one way door into a new
  draft map, with a report of what could not be carried over. Import never
  touches a published map and never runs against a live revision.

  Background:
    Given I am signed in as "ada@nosm.ca"

  Scenario: Import an OLab4 map export
    When I import "chest-pain-101-olab4.json" containing 6 nodes and 7 links
    Then the response status is 201
    And the new map has 6 nodes and 7 links
    And the new map status is "draft"
    And the new map revision is 1
    And every imported node has no assets

  Scenario: Node text and titles are carried over
    Given the export has node 1 titled "Arrival" with text "Mr Bell, 58."
    When I import the export
    Then the imported node 1 is titled "Arrival" with text "Mr Bell, 58."

  Scenario: Link topology survives id remapping
    Given the export links node 1 to node 4 at response order 2
    When I import the export
    Then the imported map has a link from the imported node 1 to the imported node 4 as display number 2
    And the imported link has a new id that is unique in the new map

  Scenario: Import is a dry run first
    When I import "chest-pain-101-olab4.json" in dry run mode
    Then the response status is 200
    And the report lists 6 nodes and 7 links to create
    And no map is created

  Scenario: Unsupported elements are reported, not fatal
    Given the export contains a question bank "SJT chest pain" and a lightning rule
    When I import the export
    Then the response status is 201
    And the report lists 2 unsupported elements
    And the imported map is still usable

  Scenario: A duplicate slug is refused
    Given a map "chest-pain-101" exists
    When I import an export whose slug is "chest-pain-101"
    Then the response status is 409
    And the error names the existing map

  Scenario: Import from legacy labyrinth XML
    Given the file "labyrinth-v3.xml" describes a labyrinth with 8 nodes
    When I import the file
    Then the response status is 201
    And the new map has 8 nodes
    And the start node is the labyrinth root node

  Scenario: An unparseable file is rejected without side effects
    When I import "broken.json"
    Then the response status is 422
    And the error includes the line and column of the first syntax error
    And no map is created

  Scenario: A large import is bounded
    Given an export with 5000 nodes
    When I import the export
    Then the response status is 422
    And the error says the import exceeds the limit of 2000 nodes
