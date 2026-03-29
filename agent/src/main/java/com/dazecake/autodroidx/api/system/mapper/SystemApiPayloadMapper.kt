package com.dazecake.autodroidx.api.system.mapper

import com.dazecake.autodroidx.api.system.response.FocusedComponentPayload
import com.dazecake.autodroidx.runtime.shell.FocusedComponent

internal fun unsupportedSystemHandler(): Nothing = error("Selected provider is not implemented yet")

internal fun FocusedComponent.toFocusedComponentPayload(provider: String): FocusedComponentPayload =
    FocusedComponentPayload(
        packageName = packageName,
        activityName = activityName,
        componentName = componentName,
        provider = provider,
        source = source,
        rawLine = rawLine,
    )

internal fun FocusedComponent?.requireFocusedComponentPayload(provider: String): FocusedComponentPayload {
    val focused = this ?: error("Accessibility provider has no current activity snapshot")
    return FocusedComponentPayload(
        packageName = focused.packageName,
        activityName = focused.activityName,
        componentName = focused.componentName,
        provider = provider,
        source = focused.source,
        rawLine = focused.rawLine,
    )
}
