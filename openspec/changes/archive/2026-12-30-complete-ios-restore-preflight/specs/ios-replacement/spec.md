# Spec Delta

## ADDED Requirements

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
