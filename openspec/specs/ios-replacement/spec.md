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

### Requirement: Prepared restore space

iOS SHALL keep enough room to verify the previous active undo during compensation and reclaim the prepared restore's own interrupted installation copy before replay checks.

#### Scenario: Interrupted restore before rename

- **WHEN** a prepared restore leaves a temporary incoming copy in the live directory and that copy occupies space needed for compensation
- **THEN** replay reclaims that copy before validation and restores the exact pre-image while preserving unrelated files
- **AND** if replay itself is interrupted, its abandoned validation copy cannot consume the space needed to check the earlier undo on Retry
- **AND** if cleanup or directory sync fails, the attempt and its immutable sources remain available for Retry

#### Scenario: Larger previous undo

- **WHEN** the earlier active undo needs more validation space than either image of a new restore
- **THEN** the restore rejects insufficient space before publishing another undo or claiming the journal
- **AND** the exact peak plus the reserve passes the capacity check whether the live or incoming database is larger
- **AND** a smaller previous undo does not reduce the space needed to validate either image

### Requirement: Training key round trip

iOS SHALL admit an incoming training identifier only if it is stored as the same SQLite text value used to retrieve the training by ID.

#### Scenario: Noncanonical training key

- **WHEN** a snapshot stores a parseable training UUID in uppercase or compact form, or stores its canonical bytes as a BLOB
- **THEN** admission rejects it before live replacement and the original training remains readable
- **AND** a canonical key for the same UUID allows a training from the list to be retrieved by its ID
- **AND** the new admission rule does not block replay of an already committed restore with parseable legacy keys

#### Scenario: Embedded NUL in a training key

- **WHEN** an incoming training key contains a canonical UUID followed by a NUL and additional text
- **THEN** the snapshot is refused before a journal claim or live replacement and the original training stays readable

### Requirement: Startup after unclaimed staging

When no attempt or delivery is pending, iOS SHALL reclaim abandoned staging space owned by this installation before validating the existing database and active undo. Recovery SHALL preserve the live database, the active undo and unrelated files.

#### Scenario: Staged copy blocks validation

- **WHEN** an interruption before the journal claim leaves a staged copy using space needed to validate the previous undo
- **THEN** normal startup reclaims that space and opens the original database with that undo still available
- **AND** an unfinished copy of a new undo cannot prevent validation of the previous undo

#### Scenario: Abandoned validation copy from another restore

- **WHEN** more than one interrupted restore left registered files, no undo is active and a stale validation copy occupies space needed to check the live database
- **THEN** startup reclaims that space before checking the live database, regardless of which registered owner provides the new validation file
- **AND** files outside those registered restore operations remain untouched

#### Scenario: Staging cleanup fails

- **WHEN** recovery cannot safely reclaim the abandoned staging space needed for validation
- **THEN** the original database and previous undo remain intact and Retry can complete after the fault clears
- **AND** if the directory sync failed after deletion, Retry repeats the sync before validating any database, even when the deleted file is already absent

### Requirement: Generation retirement on uncertain ownership

iOS SHALL retire the drained generation when the journal claim is ambiguous, keep ordinary admission sealed and retain the evidence needed for recovery.

#### Scenario: Lost claim acknowledgement

- **WHEN** a restore or user undo reaches Prepared and the journal reply is lost
- **THEN** the old draft owner is cleared and its background work stops without waiting for Retry
- **AND** Retry reconciles the recorded attempt without admitting the retired generation
