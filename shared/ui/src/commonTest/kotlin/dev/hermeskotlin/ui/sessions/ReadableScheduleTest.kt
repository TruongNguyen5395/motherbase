package dev.hermeskotlin.ui.sessions

import kotlin.test.Test
import kotlin.test.assertEquals

class ReadableScheduleTest {

    @Test
    fun commonCronShapesAreRead() {
        assertEquals(ReadableSchedule.Daily("09:00"), readableSchedule("0 9 * * *"))
        assertEquals(ReadableSchedule.Weekdays("18:30"), readableSchedule("30 18 * * 1-5"))
        assertEquals(ReadableSchedule.Weekly(1, "07:05"), readableSchedule("5 7 * * 1"))
        // Both 0 and 7 are Sunday.
        assertEquals(ReadableSchedule.Weekly(0, "07:05"), readableSchedule("5 7 * * 7"))
        assertEquals(ReadableSchedule.Weekly(0, "07:05"), readableSchedule("5 7 * * 0"))
        assertEquals(ReadableSchedule.EveryMinutes(15), readableSchedule("*/15 * * * *"))
        assertEquals(ReadableSchedule.EveryHours(2), readableSchedule("0 */2 * * *"))
        assertEquals(ReadableSchedule.HourlyWindow("08:00", "22:00"), readableSchedule("0 8-22 * * *"))
        assertEquals(ReadableSchedule.DailyTimes(listOf("07:00", "12:00", "18:00")), readableSchedule("0 7,12,18 * * *"))
    }

    @Test
    fun anythingElsePassesThrough() {
        assertEquals(ReadableSchedule.AsIs("every 30m"), readableSchedule("every 30m"))
        assertEquals(ReadableSchedule.AsIs("*/15 9-17 * * *"), readableSchedule("*/15 9-17 * * *"))
        assertEquals(ReadableSchedule.AsIs("0 9 1 * *"), readableSchedule("0 9 1 * *"))
        assertEquals(ReadableSchedule.AsIs("0 9 * * -1"), readableSchedule("0 9 * * -1"))
    }
}
