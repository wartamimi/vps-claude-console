package com.vpsclaude.console.core.common

import javax.inject.Qualifier

/** A process-wide scope for work that must outlive a screen (connections, running turns). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
