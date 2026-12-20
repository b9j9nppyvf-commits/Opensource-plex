package dev.sonica.app.core.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class SleepTimerOption(val label: String, val minutes: Int?) {
    OFF("Off", null),
    END_OF_TRACK("End of Track", 0),
    MIN_15("15 minutes", 15),
    MIN_30("30 minutes", 30),
    MIN_45("45 minutes", 45),
    MIN_60("60 minutes", 60)
}

data class SleepTimerState(
    val activeOption: SleepTimerOption = SleepTimerOption.OFF,
    val remainingSeconds: Int = 0
) {
    val isActive: Boolean get() = activeOption != SleepTimerOption.OFF
}

class SleepTimerController(
    private val scope: CoroutineScope,
    private val onSetVolume: (Float) -> Unit,
    private val onPause: () -> Unit
) {
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var timerJob: Job? = null

    fun setTimer(option: SleepTimerOption) {
        timerJob?.cancel()
        onSetVolume(1.0f)

        when (option) {
            SleepTimerOption.OFF -> {
                _state.value = SleepTimerState()
            }

            SleepTimerOption.END_OF_TRACK -> {
                _state.value = SleepTimerState(activeOption = SleepTimerOption.END_OF_TRACK, remainingSeconds = 0)
            }

            else -> {
                val totalSeconds = (option.minutes ?: 15) * 60
                _state.value = SleepTimerState(activeOption = option, remainingSeconds = totalSeconds)
                timerJob = scope.launch {
                    var rem = totalSeconds
                    while (isActive && rem > 0) {
                        delay(1_000L)
                        rem--
                        _state.value = SleepTimerState(activeOption = option, remainingSeconds = rem)
                        // Gentle 8-second fade-out at the end
                        if (rem in 1..8) {
                            onSetVolume(rem / 8.0f)
                        }
                    }
                    if (isActive) {
                        onPause()
                        onSetVolume(1.0f)
                        _state.value = SleepTimerState()
                    }
                }
            }
        }
    }

    fun onTrackEnded() {
        if (_state.value.activeOption == SleepTimerOption.END_OF_TRACK) {
            onPause()
            _state.value = SleepTimerState()
        }
    }

    fun cancel() {
        timerJob?.cancel()
        onSetVolume(1.0f)
        _state.value = SleepTimerState()
    }
}
