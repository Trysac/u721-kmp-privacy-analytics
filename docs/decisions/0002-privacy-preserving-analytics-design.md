# Privacy-preserving analytics design

Status: accepted (generated, pending human review)

## Context

Common analytics kits send identifiers and free text by default, creating privacy incidents.

## Decision

Implement a consent-gated, schema-constrained analytics library that aggregates counts locally and only sends noise-perturbed, day-batched data with random IDs.

## Consequences

The library provides strong privacy defaults but relies on developers to configure schema, noise parameters, and consent correctly. It does not handle user identification, sessions, or funnels.
