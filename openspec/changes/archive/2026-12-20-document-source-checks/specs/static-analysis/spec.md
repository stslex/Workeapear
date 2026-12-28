# Spec Delta

## ADDED Requirements

### Requirement: Tracked personal data

The tracked-file check SHALL reject non-placeholder email addresses and prohibited names in
scanned text unless the individual match has an exception for that exact file and value.

#### Scenario: Mixed email addresses

- **WHEN** a reserved placeholder and a non-exempt real address occur on the same line
- **THEN** the check reports the real address regardless of their order

#### Scenario: Copied exception

- **WHEN** an exempt literal appears in a different scanned file
- **THEN** the original exception does not excuse the copy

### Requirement: Wear transport source restrictions

The Wear transport check SHALL reject tracked Java sources and suppressions that silence
the transport checks in scanned Kotlin files, including approved transport owners.

#### Scenario: Tracked Java

- **WHEN** a Java source is tracked even under the lint rules directory
- **THEN** the check rejects the file

#### Scenario: Suppressed transport rule

- **WHEN** an approved transport owner suppresses the Wear data layer rule
- **THEN** the check reports the suppression
