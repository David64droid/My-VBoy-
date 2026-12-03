package com.simongellis.vvb.menu

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.simongellis.vvb.MainActivity
import com.simongellis.vvb.MainViewModel
import com.simongellis.vvb.R
import com.simongellis.vvb.databinding.GamesListFragmentBinding
import com.simongellis.vvb.databinding.MenuItemBinding
import com.simongellis.vvb.game.GameActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Start screen: a list of the games found in the folder the user picked,
 * a "+" button to pick that folder, and a gear that opens the original menu.
 */
class GamesListFragment : Fragment(), MenuProvider {
    private val viewModel: MainViewModel by viewModels({ requireActivity() })

    private var _binding: GamesListFragmentBinding? = null
    private val _adapter = GamesAdapter(::loadGame)
    private lateinit var _folderPicker: ActivityResultLauncher<Uri?>
    private var _scanJob: Job? = null
    private var _gameCount = 0

    private companion object {
        const val GAMES_FOLDER_KEY = "games_folder_uri"
        const val MAX_DEPTH = 4
        val ROM_EXTENSIONS = setOf("vb", "vboy", "zip")
    }

    private data class Rom(val name: String, val uri: Uri)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        _folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.also { saveGamesFolder(it) }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val binding = GamesListFragmentBinding.inflate(inflater, container, false)
        _binding = binding
        binding.gamesList.layoutManager = LinearLayoutManager(requireContext())
        binding.gamesList.adapter = _adapter
        binding.addFolderButton.setOnClickListener { _folderPicker.launch(null) }
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().addMenuProvider(this, viewLifecycleOwner, Lifecycle.State.RESUMED)
    }

    override fun onResume() {
        super.onResume()
        updateTitle()
        refreshGames()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _scanJob?.cancel()
        _binding = null
    }

    override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
        menuInflater.inflate(R.menu.games_list_menu, menu)
    }

    override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
        return if (menuItem.itemId == R.id.action_settings) {
            // Gear: open the original menu
            (requireActivity() as MainActivity).displayFragment(
                MainMenuFragment::class.qualifiedName!!,
                Bundle()
            )
            true
        } else {
            false
        }
    }

    private fun updateTitle() {
        requireActivity().title = getString(R.string.games_list_title, _gameCount)
    }

    private fun gamesFolder(): Uri? {
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        return prefs.getString(GAMES_FOLDER_KEY, null)?.let(Uri::parse)
    }

    private fun saveGamesFolder(uri: Uri) {
        val context = requireContext()
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
            // Permission may already be persisted, or the provider doesn't support it
        }
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putString(GAMES_FOLDER_KEY, uri.toString())
        }
        refreshGames()
    }

    private fun refreshGames() {
        val context = requireContext().applicationContext
        val folder = gamesFolder()
        _scanJob?.cancel()
        if (folder == null) {
            showGames(emptyList(), hasFolder = false)
            return
        }
        _scanJob = viewLifecycleOwner.lifecycleScope.launch {
            val roms = withContext(Dispatchers.IO) { scanFolder(context, folder) }
            showGames(roms, hasFolder = true)
        }
    }

    private fun showGames(roms: List<Rom>, hasFolder: Boolean) {
        val binding = _binding ?: return
        _gameCount = roms.size
        _adapter.items = roms
        binding.emptyMessage.apply {
            setText(if (hasFolder) R.string.games_list_no_games else R.string.games_list_no_folder)
            visibility = if (roms.isEmpty()) View.VISIBLE else View.GONE
        }
        updateTitle()
    }

    private fun scanFolder(context: Context, tree: Uri): List<Rom> {
        val roms = mutableListOf<Rom>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )

        fun walk(documentId: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < MAX_DEPTH) {
                            walk(id, depth + 1)
                        }
                    } else {
                        val dot = name.lastIndexOf('.')
                        val ext = if (dot >= 0) name.substring(dot + 1).lowercase() else ""
                        if (ext in ROM_EXTENSIONS) {
                            roms.add(
                                Rom(
                                    name.substring(0, dot),
                                    DocumentsContract.buildDocumentUriUsingTree(tree, id)
                                )
                            )
                        }
                    }
                }
            }
        }

        try {
            walk(DocumentsContract.getTreeDocumentId(tree), 0)
        } catch (_: Exception) {
            // Folder gone or permission lost: show it as empty
        }
        return roms.sortedBy { it.name.lowercase() }
    }

    private fun loadGame(rom: Rom) {
        if (viewModel.loadGame(rom.uri)) {
            startActivity(Intent(requireActivity(), GameActivity::class.java))
        }
    }

    private class GamesAdapter(val onClick: (Rom) -> Unit) :
        RecyclerView.Adapter<LoadGameMenuFragment.MenuItemViewHolder>() {
        var items: List<Rom> = emptyList()
            set(value) {
                field = value
                @Suppress("NotifyDataSetChanged")
                notifyDataSetChanged()
            }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): LoadGameMenuFragment.MenuItemViewHolder {
            val binding = MenuItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return LoadGameMenuFragment.MenuItemViewHolder(binding)
        }

        override fun onBindViewHolder(holder: LoadGameMenuFragment.MenuItemViewHolder, position: Int) {
            val rom = items[position]
            holder.binding.title.text = rom.name
            holder.binding.root.setOnClickListener { onClick(rom) }
        }

        override fun getItemCount() = items.size
    }
}
