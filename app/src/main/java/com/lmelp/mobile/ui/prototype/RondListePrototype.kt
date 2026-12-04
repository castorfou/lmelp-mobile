package com.lmelp.mobile.ui.prototype

// PROTOTYPE JETABLE (issue #214) — NE PAS MERGER.
// Question : où placer le rond ▶ dans BookListCard ? 4 emplacements A/B/C/D sur Palmarès,
// bascule par la barre flottante en bas. Les scénarios (sans Passage, vérifié, etc.) sont
// factices et distribués en rotation sur les vrais livres du Palmarès.

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.lmelp.mobile.data.model.PalmaresUi
import com.lmelp.mobile.ui.components.BookListCardDefaults
import com.lmelp.mobile.ui.components.NoteBadge
import com.lmelp.mobile.ui.lecteur.AffichageRond
import com.lmelp.mobile.ui.lecteur.BoutonEcouterPassage

/** Scénario factice d'un livre : nombre de Passages, vérifiés ou non, état du lecteur. */
private data class Scenario(
    val libelle: String,
    val nb: Int,
    val verifie: Boolean = false,
    val affichage: AffichageRond = AffichageRond.Ecouter
)

private val scenarios = listOf(
    Scenario("sans Passage", 0),
    Scenario("1 vérifié", 1, verifie = true),
    Scenario("1 non vérifié", 1),
    Scenario("3 non vérifiés", 3),
    Scenario("2 vérifiés, ⏸ en lecture", 2, verifie = true, affichage = AffichageRond.Pause),
    Scenario("1 non vérifié, spinner", 1, affichage = AffichageRond.Chargement),
    Scenario("4 vérifiés", 4, verifie = true)
)

private val variantes = listOf(
    "A" to "à gauche du titre",
    "B" to "sur la couverture",
    "C" to "colonne de droite",
    "D" to "zone d'action à droite"
)

@Composable
fun RondListePrototype(
    items: List<PalmaresUi>,
    onLivreClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val (cle, nom) = variantes[index]
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 72.dp)) {
            items(items.size, key = { items[it].livreId }) { i ->
                ProtoCard(cle, items[i], scenarios[i % scenarios.size]) { onLivreClick(items[i].livreId) }
            }
        }
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            shape = CircleShape,
            color = Color(0xFF212121),
            shadowElevation = 8.dp
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { index = (index + variantes.size - 1) % variantes.size }) {
                    Icon(Icons.Filled.ChevronLeft, "Précédent", tint = Color.White)
                }
                Text("$cle — $nom", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                IconButton(onClick = { index = (index + 1) % variantes.size }) {
                    Icon(Icons.Filled.ChevronRight, "Suivant", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun Rond(s: Scenario, modifier: Modifier = Modifier, avecPastille: Boolean = true) {
    Box(modifier = modifier) {
        BoutonEcouterPassage(onClick = {}, verifie = s.verifie, affichage = s.affichage)
        if (avecPastille && s.nb > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = 0.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary),
                contentAlignment = Alignment.Center
            ) {
                Text("${s.nb}", color = MaterialTheme.colorScheme.onTertiary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Textes(item: PalmaresUi, s: Scenario, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(item.titre, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        item.auteurNom?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Text("[${s.libelle}]", fontSize = 9.sp, color = Color.Gray, maxLines = 1)
    }
}

@Composable
private fun Calibre(item: PalmaresUi) {
    if (!item.calibreInLibrary) return
    Column(horizontalAlignment = Alignment.End) {
        Text(
            if (item.calibreLu) "✓" else "◯",
            style = MaterialTheme.typography.bodyMedium,
            color = if (item.calibreLu) Color(0xFF2E7D32) else Color.Gray
        )
        if (item.calibreLu) item.calibreRating?.let {
            Text("${it.toInt()}/10", style = MaterialTheme.typography.bodySmall, color = Color(0xFF2E7D32))
        }
    }
}

@Composable
private fun Note(item: PalmaresUi) {
    Column(horizontalAlignment = Alignment.End) {
        NoteBadge(note = item.noteMoyenne)
        Text("${item.nbAvis} avis", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Couverture(item: PalmaresUi, modifier: Modifier = Modifier) {
    if (item.urlCover != null) {
        AsyncImage(
            model = item.urlCover, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = modifier.width(BookListCardDefaults.CoverWidth).fillMaxHeight()
        )
    } else {
        Box(
            modifier.width(BookListCardDefaults.CoverWidth).fillMaxHeight()
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.AutoMirrored.Filled.MenuBook, null, modifier = Modifier.size(32.dp)) }
    }
}

@Composable
private fun ProtoCard(variante: String, item: PalmaresUi, s: Scenario, onClick: () -> Unit) {
    val rond = s.nb > 0
    Card(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .height(BookListCardDefaults.CardHeight)
            .clickable(onClick = onClick)
    ) {
        Row(Modifier.fillMaxSize()) {
            // Couverture (B : rond superposé en bas à gauche)
            Box {
                Couverture(item)
                if (variante == "B" && rond) {
                    Rond(
                        s,
                        modifier = Modifier.align(Alignment.BottomStart).padding(2.dp)
                            .clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                    )
                }
            }
            Row(
                modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (variante == "A" && rond) Rond(s)
                Textes(item, s, Modifier.weight(1f))
                Calibre(item)
                if (variante == "C" && rond) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
                        Rond(s)
                        Note(item)
                    }
                } else {
                    Note(item)
                }
            }
            if (variante == "D" && rond) {
                VerticalDivider(modifier = Modifier.fillMaxHeight().padding(vertical = 12.dp))
                Box(Modifier.width(56.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Rond(s)
                }
            }
        }
    }
}
