package com.inknotes.tablet

import com.inknotes.tablet.data.AppSettings
import com.inknotes.tablet.model.PenTool
import com.inknotes.tablet.ui.ToolHistoryTracker
import com.inknotes.tablet.ui.ToolSelectionSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class EditorToolHistoryTest {

    @Test
    fun autoDeselectEraserIsOptionalAndOffByDefault() {
        assertFalse(AppSettings().autoDeselectEraser)
    }

    @Test
    fun preservesCustomWidthAndOpacityAcrossEraserModeSwitchAndAutoReturn() {
        var state = ToolSelectionSnapshot()
        state = ToolHistoryTracker.onSelectTool(state, PenTool.PENCIL)
        state = ToolHistoryTracker.onWidthChanged(state, 2.0f)
        state = ToolHistoryTracker.onOpacityChanged(state, 0.75f)

        // Enter stroke eraser
        state = ToolHistoryTracker.onSelectTool(state, PenTool.ERASER_STROKE)
        assertEquals(PenTool.ERASER_STROKE, state.activeTool)
        assertEquals(PenTool.PENCIL, state.previousNonEraserTool)

        // Switch eraser mode to area eraser — previous tool must NOT be overwritten
        state = ToolHistoryTracker.onSelectTool(state, PenTool.ERASER_AREA)
        assertEquals(PenTool.ERASER_AREA, state.activeTool)
        assertEquals(PenTool.PENCIL, state.previousNonEraserTool)
        assertEquals(2.0f, state.previousToolWidth, 0.001f)
        assertEquals(0.75f, state.previousToolOpacity, 0.001f)

        // Auto-return after erasing restores exact PENCIL width and opacity
        state = ToolHistoryTracker.restorePreviousNonEraser(state)
        assertEquals(PenTool.PENCIL, state.activeTool)
        assertEquals(2.0f, state.activeStrokeWidth, 0.001f)
        assertEquals(0.75f, state.activeOpacity, 0.001f)
    }

    @Test
    fun restoresHighlighterAfterErasing() {
        var state = ToolSelectionSnapshot()
        state = ToolHistoryTracker.onSelectTool(state, PenTool.BALLPOINT_PEN)
        state = ToolHistoryTracker.onSelectTool(state, PenTool.HIGHLIGHTER)
        state = ToolHistoryTracker.onSelectTool(state, PenTool.ERASER_STROKE)

        state = ToolHistoryTracker.restorePreviousNonEraser(state)
        assertEquals(PenTool.HIGHLIGHTER, state.activeTool)
        assertEquals(28f, state.activeStrokeWidth, 0.001f)
        assertEquals(0.38f, state.activeOpacity, 0.001f)
    }
}
