package app.kinetic.workout.di

import android.content.Context
import android.content.ContextWrapper
import app.kinetic.workout.data.local.database.DatabaseFactory
import org.koin.core.context.GlobalContext
import org.koin.core.context.stopKoin
import kotlin.test.Test
import kotlin.test.assertSame

class KoinAndroidContextTest {
    @Test
    fun platform_singletons_retain_the_application_not_the_launching_activity() {
        val application = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
        }
        val activity = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = application
        }
        try {
            initKoin(activity)
            val factory = GlobalContext.get().get<DatabaseFactory>()
            val retained = DatabaseFactory::class.java.getDeclaredField("context").apply { isAccessible = true }.get(factory)
            assertSame(application, retained)
        } finally {
            stopKoin()
        }
    }
}
