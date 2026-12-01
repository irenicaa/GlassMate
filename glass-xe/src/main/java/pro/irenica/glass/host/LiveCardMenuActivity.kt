package pro.irenica.glass.host

import android.app.Activity
import android.content.Intent
import android.view.Menu
import android.view.MenuItem
import pro.irenica.glass.host.contacts.ContactsActivity
import pro.irenica.glass.host.navigation.NavigationActivity

class LiveCardMenuActivity : Activity() {
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        openOptionsMenu()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.host_card, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_contacts -> launch(ContactsActivity::class.java)
        R.id.action_navigation -> launch(NavigationActivity::class.java)
        R.id.action_stop -> {
            stopService(Intent(this, HostService::class.java))
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    override fun onOptionsMenuClosed(menu: Menu) {
        super.onOptionsMenuClosed(menu)
        finish()
    }

    private fun launch(destination: Class<out Activity>): Boolean {
        startActivity(Intent(this, destination))
        return true
    }
}
