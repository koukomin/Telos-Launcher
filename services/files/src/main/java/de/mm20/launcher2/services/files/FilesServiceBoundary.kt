package de.mm20.launcher2.services.files

/**
 * Boundary module for Telos Files infrastructure (network/cloud storage,
 * archives, PDF tools) that is being extracted from `:app:ui` in stages.
 * See docs/dev-notes/app-ui-split-plan.md. Infra dependencies and their
 * usages move here step by step, one CI-verified commit at a time; until a
 * group has moved, `:app:ui` still declares it directly.
 */
object FilesServiceBoundary
