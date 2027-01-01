package androidx.compose.runtime

import kotlin.reflect.KProperty

/** A value that the screen reads afresh for every picture, so nobody has to be told when it changes. */
class MutableState<T>(var value: T)

operator fun <T> MutableState<T>.getValue(owner: Any?, property: KProperty<*>): T = value

operator fun <T> MutableState<T>.setValue(owner: Any?, property: KProperty<*>, next: T) {
    value = next
}

fun <T> mutableStateOf(value: T) = MutableState(value)

fun mutableFloatStateOf(value: Float) = MutableState(value)

fun mutableIntStateOf(value: Int) = MutableState(value)

fun mutableLongStateOf(value: Long) = MutableState(value)
