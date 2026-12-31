package io.github.iamthebarrow.nibtexa.github

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import io.github.iamthebarrow.nibtexa.export.BookletPdf
import io.github.iamthebarrow.nibtexa.ui.theme.Nib
import io.github.iamthebarrow.nibtexa.ui.theme.NibTeXaTheme

/** Saves one booklet to GitHub (Phase 44). Started from the notebook once its edits are saved. */
class GitHubActivity : ComponentActivity() {

    private val viewModel: GitHubViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bookletId = intent.getStringExtra(EXTRA_BOOKLET) ?: return finish()
        viewModel.pdfRenderer = { BookletPdf(this).render(it) }
        viewModel.open(bookletId)
        enableEdgeToEdge()
        setContent {
            NibTeXaTheme {
                Scaffold(modifier = Modifier.fillMaxSize(), containerColor = Nib.palette.ground) { padding ->
                    GitHubScreen(viewModel, onClose = ::finish, Modifier.padding(padding))
                }
            }
        }
    }

    override fun onDestroy() {
        viewModel.pdfRenderer = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_BOOKLET = "booklet"

        fun intent(context: Context, bookletId: String): Intent = Intent(context, GitHubActivity::class.java).putExtra(EXTRA_BOOKLET, bookletId)
    }
}
