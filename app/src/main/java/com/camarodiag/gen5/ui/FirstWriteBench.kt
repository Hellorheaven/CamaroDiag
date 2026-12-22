package com.camarodiag.gen5.ui

import com.camarodiag.gen5.data.obd.FlexFuelWriteSandbox

/**
 * Runs the first-write rehearsal only against the isolated in-memory sandbox.
 * This deliberately has no vehicle, adapter or diagnostic-session dependency.
 */
internal object FirstWriteBench {
    fun run(): List<FunctionalTestCheck> {
        val session = FlexFuelWriteSandbox.Session.create()
        val before = session.snapshot()
        val applied = session.apply(before.value, FlexFuelWriteSandbox.Value.ENABLED)
        val afterApply = session.snapshot()
        val restored = session.restore(afterApply.value)
        val afterRestore = session.snapshot()

        val noOpSession = FlexFuelWriteSandbox.Session.create()
        val noOp = noOpSession.apply(
            FlexFuelWriteSandbox.Value.DISABLED,
            FlexFuelWriteSandbox.Value.DISABLED
        )
        val noOpSnapshot = noOpSession.snapshot()

        val transitionVerified = applied == FlexFuelWriteSandbox.Outcome.APPLIED_AND_READ_BACK &&
            afterApply.value == FlexFuelWriteSandbox.Value.ENABLED &&
            afterApply.writeCount == 1 && afterApply.restorationAvailable
        val restorationVerified = restored == FlexFuelWriteSandbox.Outcome.RESTORED_AND_READ_BACK &&
            afterRestore.value == before.value && afterRestore.writeCount == 2 &&
            afterRestore.completed && !afterRestore.restorationAvailable
        val noOpVerified = noOp == FlexFuelWriteSandbox.Outcome.NO_CHANGE &&
            noOpSnapshot.value == FlexFuelWriteSandbox.Value.DISABLED &&
            noOpSnapshot.writeCount == 0
        val isolated = FlexFuelWriteSandbox.Session::class.java.methods.none {
            it.name in setOf("connect", "send", "writeDataByIdentifier", "writeGmlanDataByIdentifier")
        }

        fun check(
            key: String,
            en: String,
            fr: String,
            passed: Boolean,
            detailEn: String,
            detailFr: String
        ) = FunctionalTestCheck(
            key = "first-write-bench:$key",
            group = "first-write-bench",
            labelEn = en,
            labelFr = fr,
            outcome = if (passed) FunctionalTestOutcome.PASSED else FunctionalTestOutcome.FAILED,
            detailEn = detailEn,
            detailFr = detailFr
        )

        return listOf(
            check(
                "synthetic-apply",
                "One synthetic transition and readback",
                "Une transition synthétique et relecture",
                transitionVerified,
                "In-memory state changed once to ENABLED; synthetic readback matched.",
                "L'état mémoire est passé une seule fois à ENABLED ; la relecture synthétique correspond."
            ),
            check(
                "explicit-restore",
                "Explicit restoration to captured original value",
                "Restauration explicite de la valeur initiale capturée",
                restorationVerified,
                "A separate synthetic restore returned to the immutable initial value; session closed.",
                "Une restauration synthétique distincte a rétabli la valeur initiale immuable ; session clôturée."
            ),
            check(
                "same-value-noop",
                "Same-value request performs no write",
                "Une demande à valeur identique ne réalise aucune écriture",
                noOpVerified,
                "NO_CHANGE; write count remained zero.",
                "NO_CHANGE ; le compteur d'écritures est resté à zéro."
            ),
            check(
                "transport-isolation",
                "No vehicle transport surface",
                "Aucune interface de transport véhicule",
                isolated,
                "Sandbox exposes no connect, send, UDS or GMLAN write method.",
                "Le bac à sable n'expose aucune méthode de connexion, d'envoi ou d'écriture UDS/GMLAN."
            )
        )
    }
}
