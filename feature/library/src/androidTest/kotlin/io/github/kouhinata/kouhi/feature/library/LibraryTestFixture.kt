package io.github.kouhinata.kouhi.feature.library

import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import io.github.kouhinata.kouhi.core.database.GroupDao
import io.github.kouhinata.kouhi.core.database.ItemDao
import io.github.kouhinata.kouhi.core.database.KouhiDatabase
import io.github.kouhinata.kouhi.core.database.KouhiDatabases
import io.github.kouhinata.kouhi.core.database.LibraryWorkLock
import io.github.kouhinata.kouhi.core.documents.importing.IMPORTS_DIR
import java.io.File
import java.util.UUID
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** One isolated database, importer, view model and provider scratch area for an instrumented test. */
internal class LibraryTestFixture : AutoCloseable {
    val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "kouhi-test-${UUID.randomUUID()}.db"
    val database: KouhiDatabase = KouhiDatabases.openMain(context, databaseName)
    val itemDao: ItemDao = database.itemDao()
    val groupDao: GroupDao = database.groupDao()
    val importer: LibraryImporter = LibraryImporter(context, itemDao, groupDao, database)
    val providerRoot: File = TestDocumentsProvider.reset(context)
    val workLock = LibraryWorkLock()
    private val sortStore = SharedPreferencesSortStore(context)
    private var createdViewModel: LibraryViewModel? = null

    fun viewModel(): LibraryViewModel = createdViewModel ?: LibraryViewModel(
        importer = importer,
        itemDao = itemDao,
        groupDao = groupDao,
        organisationDao = database.organisationDao(),
        database = database,
        sortStore = sortStore,
        appContext = context,
        workLock = workLock,
    ).also { createdViewModel = it }

    /** Writes a file under the test provider root and returns its document URI. */
    fun providerFile(relativePath: String, bytes: ByteArray): Uri {
        val file = File(providerRoot, relativePath)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return Uri.parse(TestDocumentsProvider.fileUri(file.name))
    }

    /** The plain file behind a provider document, to check the provider copy stayed untouched. */
    fun providerFileOnDisk(relativePath: String): File = File(providerRoot, relativePath)

    fun awaitState(
        viewModel: LibraryViewModel,
        timeoutMs: Long = 15_000L,
        predicate: (LibraryUiState) -> Boolean,
    ): LibraryUiState = runBlocking {
        withTimeout(timeoutMs) { viewModel.state.first(predicate) }
    }

    override fun close() {
        createdViewModel?.let { viewModel ->
            runCatching { viewModel.viewModelScope.cancel() }
        }
        runCatching { database.close() }
        runCatching { context.deleteDatabase(databaseName) }
        runCatching { providerRoot.deleteRecursively() }
        clearDirectory(File(context.filesDir, IMPORTS_DIR))
        clearDirectory(File(context.filesDir, CoverStore.COVERS_DIR))
    }

    private fun clearDirectory(directory: File) {
        runCatching {
            directory.listFiles()?.forEach { it.deleteRecursively() }
        }
    }
}
