# static-analysis Specification

## Purpose

Apply architecture and Android lint checks consistently without rewriting files during verification.

## Requirements

### Requirement: Staged selection

The installed pre-commit hook SHALL run Detekt for added, copied, modified or renamed staged .kt paths and exit before Android Lint.

#### Scenario: Rename only

- **WHEN** a Kotlin file changes path
- **THEN** Detekt runs

#### Scenario: Documentation only

- **WHEN** the index contains no matching Kotlin change
- **THEN** the hook exits successfully without running either analyzer

### Requirement: Verification mode

Detekt SHALL report without automatic correction during gates. Android Lint SHALL promote warnings to errors under the configured source scope.

#### Scenario: Correction

- **WHEN** a developer explicitly requests formatting
- **THEN** the correction command uses --auto-correct with --no-configuration-cache

#### Scenario: CI

- **WHEN** a local hook succeeded
- **THEN** CI still runs Detekt and Android Lint

### Requirement: Project rules

The rule set SHALL enforce MVI, scope, platform, paging, Wear API and test-selector boundaries in configured sources.

#### Scenario: Constructor exception

- **WHEN** a class named SettingsNavigationHandler omits required injection
- **THEN** it cannot use the exact NavigationHandler name exemption

#### Scenario: Wrong layer

- **WHEN** a restricted Wear data-layer API is used outside permitted owners
- **THEN** the custom rule reports the violation

### Requirement: UI guardrails

Covered Compose code SHALL collect paged content with collectAsItems() and keep numeric styles off localized labels.

#### Scenario: Wrapped collection

- **WHEN** a direct collectAsLazyPagingItems() is wrapped in remember
- **THEN** the paging rule still reports it

#### Scenario: Localized label

- **WHEN** a translated label uses a restricted numeric style
- **THEN** the typography rule flags the mismatch

### Requirement: Preview contracts

A checked preview SHALL render its declared subject inside the required theme scope.

#### Scenario: Substituted preview

- **WHEN** a checked preview renders a different subject from the one declared
- **THEN** the preview contract check fails

#### Scenario: Local theme substitute

- **WHEN** a preview defines its own function with the expected theme name
- **THEN** the local function cannot satisfy the required theme scope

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
