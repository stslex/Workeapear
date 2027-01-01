## ADDED Requirements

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

## MODIFIED Requirements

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
