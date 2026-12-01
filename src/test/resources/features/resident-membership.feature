@US06
Feature: Resident membership
  As a resident of a building
  I want IAM to add the building whose invitation I accepted to my account
  So that the services let me see that building through the API gateway

  Background:
    Given the resident "luis.quispe@rumi.pe" with password "Sismo-Seguro-2026" has signed up and signed in

  Scenario: The resident gets a new token that carries the building it joined
    When Building Management reports that the resident joined the building "7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d"
    And the user asks for a new token
    Then the response status is 200
    And the response lists the building "7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d"
    And the API gateway accepts the new token with the role "RESIDENT" and the building "7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d"

  Scenario: The same ResidentJoinedBuilding event delivered twice is applied once
    When Building Management reports that the resident joined the building "7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d"
    And the same ResidentJoinedBuilding event is delivered again
    Then the user belongs only to the building "7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d"
    And the event is recorded once as processed
    And IAM stores one AlertContactChanged event for the user with the building "7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d"
