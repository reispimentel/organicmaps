package app.organicmaps.wear

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import app.organicmaps.wear.protocol.WearNavigationDetails
import app.organicmaps.wear.protocol.WearTurn
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = [35])
class MainActivityTurnIconRobolectricTest : MainActivityTestBase() {
    @Test
    fun turnShowsItsArrowInsteadOfTheTitle() {
        phoneOnline = true
        val controller = createActivity()
        val activity = controller.get()
        mainLooper.idle()
        assertTrue(isTextVisible(activity, activity.getString(R.string.app_name)))
        assertNull(shownTurnIcon(activity))

        deliverDetails(activity, WearNavigationDetails(nextStreet = "Rue Victor Hugo", turn = WearTurn.SLIGHT_LEFT))

        assertEquals(R.drawable.ic_turn_left_slight, shownTurnIcon(activity))
        assertFalse(isTextVisible(activity, activity.getString(R.string.app_name)))
        controller.pause().stop().destroy()
    }

    @Test
    fun detailsWithoutTurnHideTheArrow() {
        phoneOnline = true
        val controller = createActivity()
        val activity = controller.get()
        mainLooper.idle()
        deliverDetails(activity, WearNavigationDetails(nextStreet = "Rue Victor Hugo", turn = WearTurn.RIGHT))
        assertEquals(R.drawable.ic_turn_right, shownTurnIcon(activity))

        deliverDetails(activity, WearNavigationDetails(nextStreet = "Rue Victor Hugo"))

        assertNull(shownTurnIcon(activity))
        assertTrue(isTextVisible(activity, "Rue Victor Hugo"))
        controller.pause().stop().destroy()
    }

    @Test
    fun roundaboutShowsItsExitNumber() {
        phoneOnline = true
        val controller = createActivity()
        val activity = controller.get()
        mainLooper.idle()

        deliverDetails(activity, WearNavigationDetails(turn = WearTurn.ROUNDABOUT, roundaboutExit = 1))
        assertEquals(R.drawable.ic_roundabout_exit_1, shownTurnIcon(activity))
        deliverDetails(activity, WearNavigationDetails(turn = WearTurn.ROUNDABOUT, roundaboutExit = 12))
        assertEquals(R.drawable.ic_roundabout_exit_12, shownTurnIcon(activity))
        controller.pause().stop().destroy()
    }

    @Test
    fun roundaboutWithoutKnownExitShowsThePlainIcon() {
        phoneOnline = true
        val controller = createActivity()
        val activity = controller.get()
        mainLooper.idle()

        deliverDetails(activity, WearNavigationDetails(turn = WearTurn.ROUNDABOUT))
        assertEquals(R.drawable.ic_turn_round, shownTurnIcon(activity))
        deliverDetails(activity, WearNavigationDetails(turn = WearTurn.ROUNDABOUT, roundaboutExit = 13))
        assertEquals(R.drawable.ic_turn_round, shownTurnIcon(activity))
        controller.pause().stop().destroy()
    }

    @Test
    fun expiredDetailsBringBackTheTitle() {
        phoneOnline = true
        val controller = createActivity()
        val activity = controller.get()
        mainLooper.idle()
        deliverDetails(activity, WearNavigationDetails(nextStreet = "Rue Victor Hugo", turn = WearTurn.DESTINATION))
        assertEquals(R.drawable.ic_turn_finish, shownTurnIcon(activity))

        mainLooper.idle()
        mainLooper.idleFor(6, TimeUnit.SECONDS)

        assertNull(shownTurnIcon(activity))
        assertTrue(isTextVisible(activity, activity.getString(R.string.app_name)))
        controller.pause().stop().destroy()
    }

    private fun shownTurnIcon(activity: MainActivity): Int? = views(activity.window.decorView)
        .filterIsInstance<ImageView>()
        .singleOrNull { it.visibility == View.VISIBLE }
        ?.let { shadowOf(it.drawable).createdFromResId }

    private fun isTextVisible(activity: MainActivity, text: String): Boolean = views(activity.window.decorView)
        .any { it is TextView && it.visibility == View.VISIBLE && it.text.toString() == text }

    private fun views(view: View): List<View> =
        if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else listOf(view)
}
