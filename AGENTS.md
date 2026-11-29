# CivicDesk Development Instructions

## Project Context
Read docs/CivicDesk_Project_Blueprint.md
before making architectural decisions.

## Development Approach
- Backend-first development.
- Use Java and Spring Boot.
- Use PostgreSQL and Flyway.
- Follow modular monolith architecture.
- Write maintainable, production-minded code.

## Important Rules
- Preserve the official government letter process.
- Enforce institution-level data isolation.
- Never expose one institution's data to another.
- Write tests for business logic and authorization.
- Do not implement all 11 services at once.
- Follow the approved project blueprint.