package com.camarodiag.gen5.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class ActionMenuGuideTest {
    @Test fun ownerMenuIsOrderedAndEndsWithLicenseAndAbout() {
        val sections = actionMenuSections(ownerTestsAllowed = true, licenseEnabled = true)
        val tabs = sections.flatMap { it.tabs }
        assertEquals(4, sections.size)
        assertEquals(tabs.size, tabs.toSet().size)
        assertEquals(
            listOf(DiagTab.OBD_SCAN, DiagTab.MODULES, DiagTab.MILEAGE,
                DiagTab.CAN_SNIFFER, DiagTab.CALIBRATION, DiagTab.FLEXFUEL, DiagTab.CONTROL,
                DiagTab.FUNCTIONAL_TESTS, DiagTab.FIREBASE_TESTS, DiagTab.OBD_SIMULATOR,
                DiagTab.GUIDE, DiagTab.UPDATES, DiagTab.LICENSE, DiagTab.ABOUT), tabs)
    }

    @Test fun flexFuelHasDedicatedPremiumScreenWithExplicitUnqualifiedStatus() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val premium = ui.substringAfter("val premiumTabs = remember").substringBefore("val lang by")
        assertTrue(premium.contains("DiagTab.FLEXFUEL"))
        val screen = ui.substringAfter("DiagTab.FLEXFUEL -> key(").substringBefore("DiagTab.CALIBRATION -> CalibrationWorkspaceScreen(")
        assertTrue(screen.contains("R.string.flexfuel_status_indeterminate"))
        assertTrue(screen.contains("R.string.flexfuel_vehicle_not_qualified"))
        assertTrue(screen.contains("Lfx2012FlexFuelCard"))
        assertTrue(screen.contains("viewModel.readLfx2012FuelSnapshot()"))
        assertTrue(screen.contains("busy = fuelBusy"))
        for (locale in listOf("values", "values-fr")) {
            val strings = File("src/main/res/$locale/strings.xml").readText()
            for (name in listOf("tab_flexfuel", "flexfuel_status_indeterminate",
                "flexfuel_status_unqualified", "flexfuel_vehicle_not_qualified")) {
                assertTrue(strings.contains("name=\"$name\""))
            }
        }
    }

    @Test fun physicalFuelSurveyAndIdentificationKeepSessionReservedUntilCleanup() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val card = File("src/main/java/com/camarodiag/gen5/ui/CalibrationWorkspaceScreen.kt").readText()
            .substringAfter("internal fun Lfx2012FlexFuelCard(")
        assertEquals(2, Regex("onStopLfx2012FuelSnapshot = viewModel::stopLfx2012FuelSnapshot").findAll(ui).count())
        assertTrue(card.contains("OutlinedButton(onClick = onStopLfx2012FuelSnapshot"))
        assertTrue(card.contains("fuelSnapshot.verifiedVin == vehicle.vin.trim()"))
        assertTrue(card.contains("fuelSnapshot.verifiedResponder != null"))
        val model = File("src/main/java/com/camarodiag/gen5/ui/MainViewModel.kt").readText()
        val calibration = File("src/main/java/com/camarodiag/gen5/ui/CalibrationViewModel.kt").readText()
        val fuel = calibration.substringAfter("fun readLfx2012FuelSnapshot()").substringBefore("fun exportLfx2012FuelHistory(")
        assertTrue(fuel.contains("obdManager.readPhysicalFuelSurvey(expectedVin, ::guard)"))
        assertTrue(fuel.contains("Lfx2012FuelReadOnly.inspectVerified(survey, expectedVin"))
        assertTrue(fuel.contains("fuelSnapshotJob?.cancel()"))
        assertFalse(fuel.contains("fuelSnapshotJob = null"))
        val gate = model.substringAfter("internal fun diagnosticCampaignPending()").substringBefore("internal fun functionalCampaignBlocked()")
        assertTrue(gate.contains("fuelSnapshotJob?.isCompleted == false"))
        assertTrue(gate.contains("calibrationIdentityJob?.isCompleted == false"))
        val identity = calibration.substringAfter("fun readCalibrationIdentification()").substringBefore("fun pinFlexFuelIdentityBaseline()")
        assertTrue(identity.contains("calibrationIdentityJob = calibrationScope.launch"))
        assertTrue(identity.contains("if (!current()) throw CancellationException"))
    }

    @Test fun nonOwnerAndDisabledRolloutKeepValidInformationSection() {
        for (licenseEnabled in listOf(true, false)) {
            val sections = actionMenuSections(ownerTestsAllowed = false, licenseEnabled = licenseEnabled)
            val tabs = sections.flatMap { it.tabs }
            assertFalse(DiagTab.FUNCTIONAL_TESTS in tabs)
            assertFalse(DiagTab.FIREBASE_TESTS in tabs)
            assertFalse(DiagTab.OBD_SIMULATOR in tabs)
            assertFalse(DiagTab.DEBUG_DOWNLOADS in tabs)
            assertEquals(licenseEnabled, DiagTab.LICENSE in tabs)
            assertEquals(DiagTab.ABOUT, tabs.last())
            assertTrue(DiagTab.UPDATES in tabs)
            assertEquals(DiagTab.GUIDE, tabs[tabs.size - (if (licenseEnabled) 4 else 3)])
        }
    }

    @Test fun pilotageAndMileageRemainReachableInTheToolsMenu() {
        for (owner in listOf(true, false)) {
            val sections = actionMenuSections(ownerTestsAllowed = owner, licenseEnabled = true)
            val tabs = sections.flatMap { it.tabs }
            assertTrue(DiagTab.MILEAGE in tabs)
            assertTrue(DiagTab.CONTROL in tabs)
            assertEquals(1,tabs.count { it == DiagTab.CONTROL })
        }
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        assertTrue(ui.contains("DiagTab.CONTROL -> key(accountUid)"))
        assertTrue(ui.contains("VehicleControlsScreen("))
        assertTrue(ui.contains("onProbeBody = viewModel::probePilotageBody"))
        assertTrue(ui.contains("onStopBodyProbe = { viewModel.stopPilotageBodyProbe("))
        // Visible navigation is not evidence that actuator commands are qualified.
    }

    @Test fun guideRoutesAreUniqueAndOwnerGated() {
        val public = guideTasks(false).map { it.destination }
        val owner = guideTasks(true).map { it.destination }
        assertEquals(public.size, public.toSet().size)
        assertEquals(owner.size, owner.toSet().size)
        assertFalse(DiagTab.FUNCTIONAL_TESTS in public)
        assertFalse(DiagTab.DEBUG_DOWNLOADS in owner)
        assertEquals(public.toSet() + DiagTab.FUNCTIONAL_TESTS, owner.toSet())
        assertTrue(DiagTab.CAN_SNIFFER in public)
        assertTrue(DiagTab.CALIBRATION in public)
        assertTrue(DiagTab.ABOUT in public)
    }

    @Test fun publicReleaseUpdaterCannotDiscoverDebugApks() {
        val ui = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
        val updater = File("src/main/java/com/camarodiag/gen5/ui/UpdateManager.kt").readText()
        assertTrue(updater.contains("check(!BuildConfig.DEBUG)"))
        assertTrue(updater.contains("val wanted = \"CamaroDiag-release.apk\""))
        assertFalse(updater.contains("val wanted = if (channel == \"debug\")"))
        assertTrue(updater.contains("if (!ownerTestsAllowed) return"))
        assertTrue(ui.contains("if (ownerTestsAllowed) item { DebugDownloadsScreen() }"))
    }

    @Test fun guideSearchCannotBypassOwnerTaskSelection() {
        val guide = File("src/main/java/com/camarodiag/gen5/ui/CamaroDiagApp.kt").readText()
            .substringAfter("fun HardwareGuideScreen(").substringBefore("@Suppress")
        assertTrue(guide.contains("val features = guideTasks(ownerTestsAllowed)"))
        assertTrue(guide.contains("val visibleFeatures = features.filter"))
        assertTrue(guide.contains("items(visibleFeatures"))
        assertTrue(guide.contains("key = { \"quick-\" + it.destination.name }"))
        assertTrue(guide.contains("key = { \"feature-\" + it.destination.name }"))
        assertTrue(guide.contains("guide_no_matching_task"))
        for (locale in listOf("values", "values-fr")) {
            val labels = File("src/main/res/$locale/strings.xml").readText()
            for (key in listOf("guide_adapter_stn_body", "guide_adapter_j2534_body",
                "guide_adapter_doip_body", "guide_adapter_native_body", "guide_search_tasks"))
                assertTrue(labels.contains("name=\"$key\""))
        }
    }

    @Test fun guideHasLocalizedTaskAndSafetyCopy() {
        val required = listOf("guide_title", "guide_intro", "guide_vehicle_step_title",
            "guide_scan_step_body", "guide_can_body", "guide_maps_body",
            "guide_tests_body", "guide_updates_body", "guide_safety_body",
            "menu_group_information", "guide_open_screen", "guide_mileage_title", "guide_mileage_body", "guide_about_title", "guide_about_body")
        for (locale in listOf("values", "values-fr")) {
            val file = File("src/main/res/$locale/strings.xml")
            val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(file).getElementsByTagName("string")
            val labels = (0 until nodes.length).map { nodes.item(it) as Element }
                .associate { it.getAttribute("name") to it.textContent }
            assertTrue("Guide labels missing in $locale",
                required.all { !labels[it].isNullOrBlank() })
        }
    }

    @Test fun contextualHelpUsesRegisteredResourcesWithoutOpeningProtectedScreens(){
        val registered=com.camarodiag.gen5.knowledge.KnowledgeApplicationHelp.resources.map{it.body}.toSet()
        val normal=DiagTab.entries.mapNotNull{tab->screenHelpResource(tab,false)?.let{tab to it}}.toMap()
        val owner=DiagTab.entries.mapNotNull{tab->screenHelpResource(tab,true)?.let{tab to it}}.toMap()
        assertEquals(13,normal.size)
        assertEquals(14,owner.size)
        assertTrue(owner.values.all{it in registered})
        assertFalse(DiagTab.FUNCTIONAL_TESTS in normal)
        for(tab in listOf(DiagTab.LICENSE,DiagTab.FIREBASE_TESTS,DiagTab.OBD_SIMULATOR,DiagTab.DEBUG_DOWNLOADS))
            assertFalse(tab in owner)
        assertEquals(com.camarodiag.gen5.R.string.control_gm_body_notice,normal[DiagTab.CONTROL])
        assertEquals(com.camarodiag.gen5.R.string.flexfuel_knowledge_notice,normal[DiagTab.FLEXFUEL])
    }
}
