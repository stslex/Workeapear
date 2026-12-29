## ADDED Requirements

### Requirement: Replacement trial evidence

Installed iOS replacement trials SHALL demonstrate a real database lease timeout and associate each XCTest interval with its own invocation.

#### Scenario: Lease timeout attribution

- **WHEN** a warm replacement is rejected before staging completes or while draining UI users
- **THEN** the fixture cannot report a database lease timeout
- **AND** only a database drain timeout with the original generation still available can satisfy the probe

#### Scenario: Invocation interval

- **WHEN** trial timestamps are missing, nonfinite, reversed or outside the current invocation
- **THEN** the trial fails even if the device, test identity and receipts match
