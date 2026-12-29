# ios-replacement Specification

## Purpose

Switch local data generations in process and recover from interruptions on subsequent iOS launches.

## Requirements

### Requirement: Preflight and switch

Replacement SHALL validate a private staged source, check capacity, drain old work and preserve the precise pre-image before installing incoming data.

#### Scenario: Late write

- **WHEN** a write succeeds during staging before the final checkpoint
- **THEN** the compensation image includes it

#### Scenario: Insufficient storage

- **WHEN** the capacity check cannot establish safe space
- **THEN** no immutable undo is published and the journal remains unclaimed

#### Scenario: Successful switch

- **WHEN** commit, verification, terminal delivery and activation succeed
- **THEN** a fresh generation reads it without a process restart

### Requirement: Prepared replay

A prepared restore SHALL compensate from its own undo even after live rename.

#### Scenario: Interrupted rename

- **WHEN** incoming rows are installed without durable commit
- **THEN** ordinary launch restores the owned pre-image

#### Scenario: Missing undo

- **WHEN** only a previous attempt has an undo file
- **THEN** the app retains evidence and refuses to substitute that file

### Requirement: Committed replay

Committed restore recovery SHALL verify the required staged source and existing live data without creating a missing database.

#### Scenario: Transient failure

- **WHEN** opening the committed database fails temporarily
- **THEN** the journal remains available to Retry

#### Scenario: Invalid candidate

- **WHEN** the committed live schema is rejected and the owned undo is usable
- **THEN** compensation uses that exact undo

#### Scenario: Verified commit

- **WHEN** incoming data is valid but its undo is absent
- **THEN** the incoming rows remain and an unrelated earlier undo is cleared

#### Scenario: Pending delivery

- **WHEN** terminal publication fails after commit
- **THEN** normal serving can remain blocked and Retry can publish for the same owner without another swap

#### Scenario: Committed rollback

- **WHEN** the rollback has already consumed its source
- **THEN** finalization can resume without repeating the rollback

### Requirement: Undo admission

iOS SHALL reject obsolete undo choices and recheck storage after creating the validation copy before claiming the rollback.

#### Scenario: Delayed choice

- **WHEN** an earlier confirmation arrives after a newer undo has replaced its target
- **THEN** the obsolete request cannot consume the newer undo

#### Scenario: Capacity changes during validation

- **WHEN** storage falls below the required capacity after the validation copy is made
- **THEN** the rollback is refused before claiming the attempt and the existing application stays usable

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

### Requirement: Rollback verification space

iOS SHALL check the peak storage needed to install and verify the undo image before claiming user undo and before replay installation.

#### Scenario: Larger undo image

- **WHEN** installing the undo would leave too little room for its live verification copy and the reserve, even after reclaiming the previous live file
- **THEN** the capacity check refuses the installation
- **AND** the exact peak plus the reserve satisfies this check
