package com.quranhub.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quranhub.app.R

/** Credits for the Quran text, fonts and recitations the app uses. */
@Composable
fun SourcesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onBack)
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Text(stringResource(R.string.sources), style = MaterialTheme.typography.headlineMedium)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(stringResource(R.string.mushaf), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp))
            KfgqpcCredit()
            Text(stringResource(R.string.tafsir), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
            com.quranhub.app.data.TafsirBook.all.forEach { book ->
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Text("تفسير ${book.name}", style = MaterialTheme.typography.bodyMedium)
                        Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(stringResource(R.string.tafsir_source), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            CreditLine("نصوص تفسيري القرطبي والطبري من المكتبة القرآنية الشاملة (qul.tarteel.ai).", LayoutDirection.Rtl, Modifier.padding(top = 8.dp))
            CreditLine("Al-Qurtubi and At-Tabari text from the Quranic Universal Library (qul.tarteel.ai).", LayoutDirection.Ltr, Modifier.padding(top = 4.dp))
            CreditLine("إعراب الكلمات من «شجرة القرآن النحوية» (The Quranic Treebank، NoorBayan، رخصة MIT)، المبنية على «المدونة القرآنية» للدكتور قيس دوكس رحمه الله (corpus.quran.com).", LayoutDirection.Rtl, Modifier.padding(top = 8.dp))
            CreditLine("Word i'rab from The Quranic Treebank by NoorBayan (MIT licence), built on the Quranic Arabic Corpus by Dr. Kais Dukes (corpus.quran.com).", LayoutDirection.Ltr, Modifier.padding(top = 4.dp))
            Text(stringResource(R.string.recitations), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
            CreditLine("التلاوات من موقع mp3quran.net وموقع everyayah.com، ولكل قارئ حقوق تلاوته.", LayoutDirection.Rtl)
            CreditLine("Recitations from mp3quran.net and everyayah.com; each recitation belongs to its reciter.", LayoutDirection.Ltr, Modifier.padding(top = 4.dp))
            Text(stringResource(R.string.recite_check), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
            Text(stringResource(R.string.recite_credit), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The attribution KFGQPC asked for, always in both Arabic and English, whatever the app language. */
object KfgqpcCreditText {
    const val ARABIC = "خط ونص روايتي حفص عن عاصم وورش عن نافع من مجمع الملك فهد لطباعة المصحف الشريف بالمدينة المنورة، يُستخدم بإذنه ودون أي تعديل."
    const val ENGLISH = "Ḥafṣ ʿan ʿĀṣim and Warsh ʿan Nāfiʿ fonts and text by the King Fahd Complex for the Printing of the Holy Quran, Madinah. Used with permission, unmodified."
}

@Composable
fun KfgqpcCredit(modifier: Modifier = Modifier) {
    Column(modifier) {
        CreditLine(KfgqpcCreditText.ARABIC, LayoutDirection.Rtl)
        CreditLine(KfgqpcCreditText.ENGLISH, LayoutDirection.Ltr, Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun CreditLine(text: String, direction: LayoutDirection, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Start, modifier = modifier.fillMaxWidth())
    }
}
