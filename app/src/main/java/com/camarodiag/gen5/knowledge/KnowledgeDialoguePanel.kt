package com.camarodiag.gen5.knowledge

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun KnowledgeDialoguePanel(corpus: KnowledgeCorpus, context: KnowledgeContext, french: Boolean,
    close: () -> Unit) {
    fun tr(fr:String,en:String)=if(french)fr else en
    var turns by remember(corpus,context) { mutableStateOf<List<KnowledgeDialogue.Turn>>(emptyList()) }
    var codes by remember(corpus,context) { mutableStateOf("") }
    var symptoms by remember(corpus,context) { mutableStateOf("") }
    var busy by remember(corpus,context) { mutableStateOf(false) }
    var error by remember(corpus,context) { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val scroll=rememberScrollState()
    val observation=remember(codes,symptoms) { runCatching { KnowledgeDialogue.parse(codes,symptoms) }.getOrNull() }
    LaunchedEffect(turns.size) { if(turns.isNotEmpty()) scroll.animateScrollTo(scroll.maxValue) }
    AlertDialog(
        onDismissRequest=close,
        title={Text(tr("Dialogue diagnostic local","Local diagnostic dialogue"))},
        text={
            Column(Modifier.verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(listOf(context.make,context.model,context.year?.toString().orEmpty(),context.engine)
                    .filter { it.isNotBlank() }.joinToString(" · "),fontWeight=FontWeight.Bold)
                Text(tr("Assistant documentaire guidé, sans modèle distant. Aucun envoi ni historique enregistré.",
                    "Guided documentary assistant, no remote model. No upload or saved history."),fontSize=12.sp)
                Text(tr("Indiquez les codes actuels et les symptômes techniques. Ne saisissez aucune donnée personnelle.",
                    "Enter current codes and technical symptoms. Do not enter personal data."),fontSize=12.sp)
                for(turn in turns) {
                    HorizontalDivider()
                    Text(tr("Échange","Turn")+" "+turn.number,fontWeight=FontWeight.Bold)
                    Text(turn.observation.codes.sorted().joinToString(" · "))
                    if(turn.observation.symptoms.isNotBlank()) Text(turn.observation.symptoms)
                    Text(tr("Réponse documentaire","Documentary response"),fontWeight=FontWeight.SemiBold)
                    Text(tr("Références : ","References: ")+turn.hits.size,fontSize=12.sp)
                    // Keep the full evidence for the latest turn only in the visible UI.
                    if(turn==turns.last()) {
                        turn.coverage?.let{KnowledgeCoverageResults(it,french)}
                        KnowledgeResults(turn.hits,french)
                        KnowledgeCommunityResults(turn.communityLeads,french)
                        for(check in turn.checks) Text(when(check) {
                            KnowledgeDialogue.Check.SCOPE->tr("Vérifier le périmètre véhicule.","Verify vehicle scope.")
                            KnowledgeDialogue.Check.COMBINATION->tr("Vérifier la combinaison de défauts requise.","Verify required code combination.")
                            KnowledgeDialogue.Check.FREEZE_FRAME->tr("Consulter les données figées disponibles.","Review available freeze-frame data.")
                            KnowledgeDialogue.Check.LIVE_DATA->tr("Consulter les mesures disponibles sans commande active.","Review available measurements without active commands.")
                            KnowledgeDialogue.Check.SOURCES->tr("Contrôler les sources avant toute intervention.","Check sources before any intervention.")
                            KnowledgeDialogue.Check.INSUFFICIENT->tr("Éléments documentaires insuffisants.","Insufficient documentary evidence.")
                        },fontSize=12.sp)
                    }
                }
                OutlinedTextField(codes,{codes=it.take(256);error=false},label={Text(tr("Codes actuels","Current DTCs"))},
                    enabled=!busy,singleLine=true,modifier=Modifier.fillMaxWidth())
                OutlinedTextField(symptoms,{symptoms=it.take(256);error=false},label={Text(tr("Symptômes techniques","Technical symptoms"))},
                    enabled=!busy,modifier=Modifier.fillMaxWidth())
                if(turns.isNotEmpty()) Text(tr("Les observations de cet échange remplacent les précédentes, sans fusion de captures.",
                    "Observations in this turn replace the previous ones, without merging scans."),fontSize=11.sp)
                if(error) Text(tr("Analyse indisponible.","Analysis unavailable."),color=MaterialTheme.colorScheme.error)
                if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(enabled=!busy&&observation!=null&&turns.size<KnowledgeDialogue.MAX_TURNS,onClick={
                    val input=observation ?: return@Button
                    val previous=turns.lastOrNull()
                    busy=true;error=false
                    scope.launch {
                        try {
                            val result=withContext(Dispatchers.Default) { KnowledgeDialogue.evaluate(corpus,context,previous,input) }
                            turns=turns+result
                        } catch(e:CancellationException) { throw e }
                        catch(_:Exception) { error=true }
                        finally { busy=false }
                    }
                }) { Text(if(turns.isEmpty()) tr("Analyser","Analyze") else tr("Affiner","Refine")) }
                if(turns.size==KnowledgeDialogue.MAX_TURNS) Text(tr("Limite atteinte : recommencez une session.","Limit reached: start a new session."))
            }
        },
        confirmButton={TextButton(onClick=close){Text(tr("Fermer","Close"))}},
        dismissButton={TextButton(enabled=!busy,onClick={turns=emptyList();codes="";symptoms="";error=false}){Text(tr("Réinitialiser","Reset"))}}
    )
}
