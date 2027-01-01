## ADDED Requirements

### Requirement: Rollback verification space

iOS SHALL check the peak storage needed to install and verify the undo image before claiming user undo and before replay installation.

#### Scenario: Larger undo image

- **WHEN** installing the undo would leave too little room for its live verification copy and the reserve, even after reclaiming the previous live file
- **THEN** the capacity check refuses the installation
- **AND** the exact peak plus the reserve satisfies this check
