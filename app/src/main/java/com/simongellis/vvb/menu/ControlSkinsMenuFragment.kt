package com.simongellis.vvb.menu

import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.simongellis.vvb.R
import com.simongellis.vvb.game.ControlSkins

/**
 * Lets the user pick a PNG image for each on-screen control.
 */
class ControlSkinsMenuFragment : PreferenceFragmentCompat() {
    private var _pendingControl: String? = null

    private val _imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val control = _pendingControl
        _pendingControl = null
        if (uri != null && control != null) {
            val ok = ControlSkins.import(requireContext(), control, uri)
            Toast.makeText(
                context,
                if (ok) R.string.control_skin_applied else R.string.control_skin_failed,
                Toast.LENGTH_SHORT
            ).show()
            refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _pendingControl = savedInstanceState?.getString(PENDING_KEY)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PENDING_KEY, _pendingControl)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.preferences_control_skins, rootKey)

        for (name in ControlSkins.CONTROL_NAMES) {
            findPreference<Preference>("skin_$name")!!.setOnPreferenceClickListener { preference ->
                showOptions(name, preference.title.toString())
                true
            }
        }

        findPreference<Preference>("skin_remove_all")!!.setOnPreferenceClickListener {
            ControlSkins.removeAll(requireContext())
            Toast.makeText(context, R.string.control_skin_removed, Toast.LENGTH_SHORT).show()
            refresh()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        requireActivity().setTitle(R.string.control_skins_title)
        refresh()
    }

    private fun showOptions(name: String, title: String) {
        val hasSkin = ControlSkins.has(requireContext(), name)
        val options = mutableListOf(getString(R.string.control_skin_choose))
        if (hasSkin) {
            options.add(getString(R.string.control_skin_remove))
        }
        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setItems(options.toTypedArray()) { _, which ->
                if (which == 0) {
                    _pendingControl = name
                    _imagePicker.launch(arrayOf("image/png"))
                } else {
                    ControlSkins.remove(requireContext(), name)
                    Toast.makeText(context, R.string.control_skin_removed, Toast.LENGTH_SHORT).show()
                    refresh()
                }
            }
            .show()
    }

    // Show whether each control has a skin, with a small preview of it
    private fun refresh() {
        val context = context ?: return
        for (name in ControlSkins.CONTROL_NAMES) {
            val preference = findPreference<Preference>("skin_$name") ?: continue
            val bitmap = ControlSkins.load(context, name)
            if (bitmap != null) {
                preference.setSummary(R.string.control_skin_custom)
                preference.icon = BitmapDrawable(resources, bitmap)
            } else {
                preference.setSummary(R.string.control_skin_default)
                preference.icon = null
            }
        }
    }

    private companion object {
        const val PENDING_KEY = "pending_control"
    }
}
