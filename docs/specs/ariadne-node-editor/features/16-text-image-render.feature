@v1 @api @ui @runtime
Feature: Text-to-image render
  Long node text does not fit the parcel's 67 character media page. The
  controller instead shows an image that the server renders from the node:
  the title, the body text, and the numbered links. The image fills its
  4:3 card without deforming glyphs, so body text wraps at a fitted size
  and the links collapse from a single column into two columns once there
  are more than three. A node's text may be plain text or a small safe
  subset of HTML, so the editor offers rich text and the stored value is
  sanitized on the way in. Rendering happens at publish time: an image is
  part of a published revision, and a render setting change only affects
  revisions published after the change.

  Background:
    Given a published map "chest-pain-101" serves node 12
    And node 12 has content "Mr Bell is pale and sweating."
    And node 12 has four links "Ask about radiation" to 13, "Start oxygen" to 14, "Order ECG" to 15 and "Call the senior" to 16

  Scenario: The node text is plain text or a safe HTML subset
    Given node 12 content is "A <b>sharp</b> pain, <i>left</i> arm"
    When I GET "ariadne/api/map/chest-pain-101/node/12"
    Then the content element carries the markup "A <b>sharp</b> pain, <i>left</i> arm"
    And no tag other than b, strong, i, em, u, br, p, ul, ol, li, span survives

  Scenario: Unsafe markup is stripped before it is stored
    When I set node 12 content to "Hello <script>alert(1)</script> <b onclick=\"x\">world</b>"
    Then the stored content is "Hello  <b>world</b>"
    And the stored content contains no script element and no onclick attribute

  Scenario: Plain text remains plain text
    Given node 12 content is "Mr Bell is pale and sweating."
    When I publish
    Then the node renders as an image whose body is that text, unchanged

  Scenario: Node text length is bounded
    When I set node 12 content to text of 4001 characters
    Then the response status is 422
    And the error says the text is too long

  Scenario: Publishing renders a 4:3 text card
    Given textImageMode is "always" and textImageWidth is "1024"
    When I publish map "chest-pain-101"
    Then node 12 has a text image
    And the image is served from the instance image store
    And the image is 1024 pixels wide and 768 pixels high

  Scenario: The node XML carries the rendered image
    Given node 12 has a text image at "images/text/chest-pain-101/12-3.png"
    When I GET "ariadne/api/map/chest-pain-101/node/12"
    Then the response contains a textImage element with src "images/text/chest-pain-101/12-3.png"
    And the textImage element has a seconds attribute
    And the content element is unchanged

  Scenario: Four links render in two columns
    Given node 12 has four links
    When the renderer draws node 12
    Then the links are laid out in two columns
    And every link still shows its number and label

  Scenario: Three links render in one column
    Given node 12 has three links
    When the renderer draws node 12
    Then the links are laid out in a single column

  Scenario: No text image is emitted when the image mode is off
    Given textImageMode is "off"
    When I publish map "chest-pain-101"
    Then the response contains no textImage element
    And node 12 keeps the 67 character media page budget

  Scenario: A render setting never rewrites a published revision
    Given map "chest-pain-101" is published and node 12 has a text image rendered at width 1024
    When I post "textImageWidth" with value "2048"
    Then node 12 keeps its width 1024 image
    And a revision published now renders node 12 at width 2048

  Scenario: The controller presents the image instead of the truncated text
    Given node 12 has a text image and textImageSeconds is "8"
    When the controller fetches node 12
    Then the controller sets the media face to the text image url
    And the controller holds it for 8 seconds
    And the controller does not build the 67 character page

  Scenario: The editor offers rich text for node content
    When I open the asset editor and choose node 12
    Then the node content control is a rich text editor
    And the editor can toggle bold, italic, underline, colour and lists

  Scenario: The editor sends sanitized markup on save
    Given I bold the word "pale" in node 12
    When I save the node
    Then the stored content is "Mr Bell is <b>pale</b> and sweating."
