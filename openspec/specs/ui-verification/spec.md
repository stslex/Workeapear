# ui-verification Specification

## Purpose

Execute Android and installed iOS suites on their dedicated manual and release paths.

## Requirements

### Requirement: Android schedule

The Monday 05:00 UTC UI schedule SHALL target dev for smoke and regression. Manual iOS selection SHALL be explicit.

#### Scenario: Manual all

- **WHEN** the all selector runs Android suites
- **THEN** it does not implicitly include installed iOS tests

### Requirement: Installed Apple checks

Installed-app verification SHALL validate device links independently of simulator XCTest, installation durability, recovery and replacement scenarios on a pinned revision.

#### Scenario: Interrupted replacement

- **WHEN** a required crash checkpoint lacks verified process or launch evidence
- **THEN** the replacement result cannot pass

#### Scenario: Device links

- **WHEN** all arm64 device test binaries link
- **THEN** the result describes linking only

### Requirement: Replacement trial evidence

Installed iOS replacement trials SHALL demonstrate a real database lease timeout and associate each XCTest interval with its own invocation.

#### Scenario: Lease timeout attribution

- **WHEN** a warm replacement is rejected before staging completes or while draining UI users
- **THEN** the fixture cannot report a database lease timeout
- **AND** only a database drain timeout with the original generation still available can satisfy the probe

#### Scenario: Invocation interval

- **WHEN** trial timestamps are missing, nonfinite, reversed or outside the current invocation
- **THEN** the trial fails even if the device, test identity and receipts match
