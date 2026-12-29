## ADDED Requirements

### Requirement: Safe replacement admission

iOS SHALL account for peak copy space in both size orderings, validate training identifiers before switching and preserve the serving generation on safe rejection before journal ownership.

#### Scenario: Unequal snapshots

- **WHEN** free space after staging covers the sum of live and staged sizes plus the reserve but cannot cover the largest simultaneous copies
- **THEN** restore rejects before publishing undo or claiming an attempt, whether live or staged is larger

#### Scenario: Draft survives rejection

- **WHEN** the runtime drains users and rejects a restore before claiming it with a healthy original database
- **THEN** the same generation, draft owner and original data remain usable

#### Scenario: Invalid training identifier

- **WHEN** an otherwise structurally valid snapshot has a malformed training UUID
- **THEN** the app rejects it before live installation and continues to serve the original training data

### Requirement: Owner-specific recovery progress

iOS SHALL reclaim only an interrupted rollback's own temporary live copy before validation and allow dismissal of the visible failure independently of a later success.

#### Scenario: Interrupted rollback copy

- **WHEN** replay of a prepared rollback needs the space occupied by its own partial live copy
- **THEN** it reclaims that copy before checking capacity and leaves unrelated files intact
- **AND** if cleanup fails, the attempt and undo remain available for Retry

#### Scenario: Earlier failure masks success

- **WHEN** the user acknowledges the displayed failure while another owner's success awaits journal acknowledgement
- **THEN** only the displayed failure is dismissed and the new success remains actionable
