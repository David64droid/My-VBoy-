package com.simongellis.vvb.menu

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.util.LruCache
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.simongellis.vvb.MainActivity
import com.simongellis.vvb.MainViewModel
import com.simongellis.vvb.R
import com.simongellis.vvb.databinding.GameItemGridBinding
import com.simongellis.vvb.databinding.GameItemListImageBinding
import com.simongellis.vvb.databinding.GamesListFragmentBinding
import com.simongellis.vvb.databinding.MenuItemBinding
import com.simongellis.vvb.game.GameActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Start screen: the games found in the folder the user picked, a "+" button to pick that folder,
 * a button to switch between three views, and a gear that opens the original menu.
 * Pressing and holding a game lets you add or remove its cover.
 */
class GamesListFragment : Fragment(), MenuProvider {
    private val viewModel: MainViewModel by viewModels({ requireActivity() })

    private var _binding: GamesListFragmentBinding? = null
    private val _adapter = GamesAdapter()
    private lateinit var _folderPicker: ActivityResultLauncher<Uri?>
    private lateinit var _coverPicker: ActivityResultLauncher<Array<String>>
    private var _scanJob: Job? = null
    private var _gameCount = 0
    private var _viewMode = MODE_LIST
    private var _pendingCoverGame: Uri? = null

    private val _coverCache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private companion object {
        const val GAMES_FOLDER_KEY = "games_folder_uri"
        const val VIEW_MODE_KEY = "games_view_mode"
        const val PENDING_COVER_KEY = "pending_cover_game"
        const val MAX_DEPTH = 4
        val ROM_EXTENSIONS = setOf("vb", "vboy", "zip")

        const val MODE_LIST = 0 // names only (the original look)
        const val MODE_LIST_IMAGES = 1 // list with covers
        const val MODE_GRID = 2 // covers with names

        const val MENU_ADD_COVER = 1
        const val MENU_REMOVE_COVER = 2
    }

    private data class Rom(val name: String, val uri: Uri)

    private class ImageListHolder(val binding: GameItemListImageBinding) : RecyclerView.ViewHolder(binding.root)

    private class GridHolder(val binding: GameItemGridBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        _viewMode = prefs.getInt(VIEW_MODE_KEY, MODE_LIST).coerceIn(MODE_LIST, MODE_GRID)
        _pendingCoverGame = savedInstanceState?.getString(PENDING_COVER_KEY)?.let(Uri::parse)

        _folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.also { saveGamesFolder(it) }
        }
        _coverPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val game = _pendingCoverGame
            _pendingCoverGame = null
            if (uri != null && game != null) {
                saveCover(game, uri)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PENDING_COVER_KEY, _pendingCoverGame?.toString())
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val binding = GamesListFragmentBinding.inflate(inflater, container, false)
        _binding = binding
        binding.addFolderButton.setOnClickListener { _folderPicker.launch(null) }
        applyViewMode()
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
        // The button shows the view you'll get when you tap it
        menu.findItem(R.id.action_view_mode)?.setIcon(
            when (_viewMode) {
                MODE_LIST -> R.drawable.ic_view_list_images_24
                MODE_LIST_IMAGES -> R.drawable.ic_view_grid_24
                else -> R.drawable.ic_view_list_24
            }
        )
    }

    override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
        return when (menuItem.itemId) {
            R.id.action_view_mode -> {
                cycleViewMode()
                true
            }
            R.id.action_settings -> {
                // Gear: open the original menu
                (requireActivity() as MainActivity).displayFragment(
                    MainMenuFragment::class.qualifiedName!!,
                    Bundle()
                )
                true
            }
            else -> false
        }
    }

    private fun cycleViewMode() {
        _viewMode = (_viewMode + 1) % 3
        PreferenceManager.getDefaultSharedPreferences(requireContext()).edit {
            putInt(VIEW_MODE_KEY, _viewMode)
        }
        applyViewMode()
        requireActivity().invalidateMenu()
    }

    private fun applyViewMode() {
        val binding = _binding ?: return
        val list = binding.gamesList
        while (list.itemDecorationCount > 0) {
            list.removeItemDecorationAt(0)
        }
        if (_viewMode == MODE_GRID) {
            val metrics = resources.displayMetrics
            val columns = (metrics.widthPixels / metrics.density / 170f).toInt().coerceAtLeast(2)
            list.layoutManager = GridLayoutManager(requireContext(), columns)
        } else {
            list.layoutManager = LinearLayoutManager(requireContext())
            val divider = DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL)
            ContextCompat.getDrawable(requireContext(), R.drawable.games_divider)?.let(divider::setDrawable)
            list.addItemDecoration(divider)
        }
        _adapter.mode = _viewMode
        list.adapter = _adapter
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

    // ----- Covers -----

    private fun showCoverMenu(rom: Rom, anchor: View) {
        val context = requireContext()
        val hasCover = CoverStore.has(context, rom.uri)
        val popup = PopupMenu(context, anchor)
        popup.menu.add(
            Menu.NONE, MENU_ADD_COVER, Menu.NONE,
            if (hasCover) R.string.cover_change else R.string.cover_add
        )
        if (hasCover) {
            popup.menu.add(Menu.NONE, MENU_REMOVE_COVER, Menu.NONE, R.string.cover_remove)
        }
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_ADD_COVER -> {
                    _pendingCoverGame = rom.uri
                    _coverPicker.launch(arrayOf("image/*"))
                }
                MENU_REMOVE_COVER -> {
                    CoverStore.remove(context, rom.uri)
                    _adapter.notifyDataSetChanged()
                }
            }
            true
        }
        popup.show()
    }

    private fun saveCover(game: Uri, image: Uri) {
        val context = requireContext().applicationContext
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) { CoverStore.save(context, game, image) }
            if (!saved) {
                Toast.makeText(context, R.string.cover_error, Toast.LENGTH_SHORT).show()
            }
            _adapter.notifyDataSetChanged()
        }
    }

    private fun bindCover(view: ImageView, rom: Rom) {
        val file = CoverStore.file(requireContext(), rom.uri)
        val placeholder = InitialsDrawable(initialsFor(rom.name), placeholderColorFor(rom.name))
        if (!file.exists()) {
            view.setTag(R.id.cover, null)
            view.setImageDrawable(placeholder)
            return
        }

        val cacheKey = file.path + "#" + file.lastModified()
        view.setTag(R.id.cover, cacheKey)
        val cached = _coverCache.get(cacheKey)
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }
        view.setImageDrawable(placeholder)
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) }
            if (bitmap != null) {
                _coverCache.put(cacheKey, bitmap)
                if (view.getTag(R.id.cover) == cacheKey) {
                    view.setImageBitmap(bitmap)
                }
            }
        }
    }

    private inner class GamesAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var mode = MODE_LIST

        var items: List<Rom> = emptyList()
            set(value) {
                field = value
                @Suppress("NotifyDataSetChanged")
                notifyDataSetChanged()
            }

        override fun getItemViewType(position: Int) = mode

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                MODE_LIST_IMAGES -> ImageListHolder(GameItemListImageBinding.inflate(inflater, parent, false))
                MODE_GRID -> GridHolder(GameItemGridBinding.inflate(inflater, parent, false))
                else -> LoadGameMenuFragment.MenuItemViewHolder(MenuItemBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val rom = items[position]
            when (holder) {
                is ImageListHolder -> {
                    holder.binding.name.text = rom.name
                    bindCover(holder.binding.cover, rom)
                }
                is GridHolder -> {
                    holder.binding.name.text = rom.name
                    bindCover(holder.binding.cover, rom)
                }
                is LoadGameMenuFragment.MenuItemViewHolder -> {
                    holder.binding.title.text = rom.name
                }
            }
            holder.itemView.setOnClickListener { loadGame(rom) }
            holder.itemView.setOnLongClickListener {
                showCoverMenu(rom, it)
                true
            }
        }
    }
}
