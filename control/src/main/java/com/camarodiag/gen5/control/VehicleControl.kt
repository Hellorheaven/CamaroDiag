package com.camarodiag.gen5.control

import com.camarodiag.gen5.domain.model.VehicleProfile
import com.camarodiag.gen5.domain.model.VehicleVinMatcher

/**
 * GM body controls are deliberately capability-gated. No undocumented CAN/UDS
 * frames are sent: an action becomes executable only after a VIN/year/module-specific
 * command definition has been verified and supplied by a validated profile.
 */
enum class VehicleControlId {
    WINDOWS, SUNROOF, DOOR_LOCKS, LIGHTS, HORN, MIRRORS, TRUNK, REMOTE_START,
    HVAC_FAN_INCREASE, HVAC_FAN_DECREASE, HVAC_FAN_OFF,
    HVAC_TEMPERATURE_INCREASE, HVAC_TEMPERATURE_DECREASE,
    HVAC_AC_ON, HVAC_AC_OFF, HVAC_RECIRCULATE, HVAC_FRESH_AIR,
    HVAC_VENT_FACE, HVAC_VENT_FACE_FLOOR, HVAC_VENT_FLOOR,
    HVAC_DEFOG_WINDSHIELD_FLOOR, HVAC_DEFROST_WINDSHIELD,
    HVAC_REAR_DEFOG_ON, HVAC_REAR_DEFOG_OFF,
    HVAC_HEATED_SEAT_DRIVER, HVAC_HEATED_SEAT_PASSENGER
}
enum class VehicleControlGroup { BODY, CLIMATE }
enum class VehicleControlTarget { BCM, HVAC, REAR_DEFOG_CIRCUIT, SEAT_HEATING }

enum class ControlAvailability { NOT_IMPLEMENTED, NOT_VERIFIED, AVAILABLE, NOT_EQUIPPED }

data class VehicleControlCapability(
    val id: VehicleControlId,
    val titleFr: String,
    val titleEn: String,
    val availability: ControlAvailability = ControlAvailability.NOT_IMPLEMENTED,
    val explanationFr: String,
    val explanationEn: String,
    val vehicleContext: String = "",
    val group: VehicleControlGroup = VehicleControlGroup.BODY,
    val target: VehicleControlTarget = VehicleControlTarget.BCM
)

class VehicleControlCatalog {
    fun forVehicle(vehicle: VehicleProfile,
                   qualifiedClimateActions: Set<VehicleControlId> = emptySet()): List<VehicleControlCapability> {
        val vehicleContext = "Camaro " + vehicle.modelYear + " • " + vehicle.engine.rpo + " • " + vehicle.market.code
        return listOf(
        VehicleControlCapability(VehicleControlId.WINDOWS, "Vitres", "Windows", explanationFr = "Commande GM à identifier et valider pour le BCM de ce VIN. Aucune trame universelle n'est supposée.", explanationEn = "GM command must be identified and validated for this VIN's BCM. No universal frame is assumed."),
        VehicleControlCapability(VehicleControlId.SUNROOF, "Toit ouvrant", "Sunroof", explanationFr = "Disponible uniquement si le véhicule en est équipé et si le BCM expose une commande validée.", explanationEn = "Only if equipped and a validated BCM command is available."),
        VehicleControlCapability(VehicleControlId.DOOR_LOCKS, "Verrouillage", "Door locks", explanationFr = "Commande de carrosserie protégée : adressage, sécurité et conditions véhicule à vérifier.", explanationEn = "Protected body command: addressing, security and vehicle conditions must be verified."),
        VehicleControlCapability(VehicleControlId.LIGHTS, "Éclairage", "Lights", explanationFr = "Les fonctions d'éclairage dépendent du BCM, de la finition et du marché.", explanationEn = "Lighting functions depend on BCM, trim and market."),
        VehicleControlCapability(VehicleControlId.HORN, "Klaxon", "Horn", explanationFr = "Action sonore non activable sans procédure GM vérifiée et confirmation utilisateur.", explanationEn = "Audible action stays disabled without a verified GM procedure and user confirmation."),
        VehicleControlCapability(VehicleControlId.MIRRORS, "Rétroviseurs", "Mirrors", explanationFr = "Commande à valider selon équipement et version BCM.", explanationEn = "Command must be validated for equipment and BCM version."),
        VehicleControlCapability(VehicleControlId.TRUNK, "Coffre", "Trunk", explanationFr = "Commande à valider selon carrosserie, BCM et état du véhicule.", explanationEn = "Command must be validated for body style, BCM and vehicle state."),
        VehicleControlCapability(VehicleControlId.REMOTE_START, "Démarrage à distance", "Remote start", explanationFr = "Non commandable par une trame OBD générique. Utiliser uniquement le système OEM homologué et ses interverrouillages (boîte en P, frein de stationnement, capot fermé, absence de défaut critique). CamaroDiag n'envoie aucune commande de démarrage.", explanationEn = "Not safely commandable with a generic OBD frame. Use only the OEM-approved remote-start system and its interlocks (Park, parking brake, hood closed, no critical faults). CamaroDiag does not send an engine-start command.")
        ).map { it.copy(vehicleContext = vehicleContext) } +
            climateControls(vehicleContext).map { capability ->
                // The caller supplies only actions qualified for the live vehicle,
                // module and session. A static catalog is not an actuator profile.
                val matchingProfile = vehicle.modelYear == 2012 &&
                    VehicleVinMatcher.isCamaroCandidate(vehicle.vin) &&
                    VehicleVinMatcher.modelYearFromVin(vehicle.vin) == vehicle.modelYear
                if (matchingProfile && capability.id in qualifiedClimateActions)
                    capability.copy(
                        availability = ControlAvailability.AVAILABLE,
                        explanationFr = "Commande qualifiée par le contrôleur pour la session active.",
                        explanationEn = "Command qualified by the controller for the active session."
                    )
                else capability
            }
    }

    /**
     * 2012 Camaro factory manual: blower and temperature knobs, A/C,
     * recirculation, five mutually exclusive airflow distribution modes,
     * rear window defogger, and heated seats where equipped.
     *
     * This is a REQUIREMENTS/ROUTING catalog for *real* actuator controls,
     * not a list of working CPIDs. No GDS2 VIN-independent BCM/HVAC byte
     * definition is currently installed, so these are NOT_IMPLEMENTED.
     * Climate commands must not be sent to the BCM by default: a genuine
     * HVAC controller is documented, while rear defog can traverse a relay
     * routed by other body modules, and heated seats may use separate logic.
     */
    private fun climateControls(context: String): List<VehicleControlCapability> {
        fun action(id: VehicleControlId, fr: String, en: String,
                   target: VehicleControlTarget = VehicleControlTarget.HVAC,
                   conditionFr: String = "Commande HVAC constructeur non qualifiée pour ce module/VIN.",
                   conditionEn: String = "HVAC OEM command is not qualified for this module/VIN.") =
            VehicleControlCapability(id, fr, en,
                explanationFr = conditionFr, explanationEn = conditionEn,
                vehicleContext = context, group = VehicleControlGroup.CLIMATE, target = target)

        val defoggingFr = "Le recyclage doit être désactivé lors du désembuage/dégivrage avant. Commande HVAC à qualifier."
        val defoggingEn = "Recirculation must be off during front defog/defrost. HVAC command must be qualified."
        return listOf(
            action(VehicleControlId.HVAC_FAN_INCREASE, "Ventilation +", "Fan +"),
            action(VehicleControlId.HVAC_FAN_DECREASE, "Ventilation −", "Fan −"),
            action(VehicleControlId.HVAC_FAN_OFF, "Ventilation arrêt", "Fan off"),
            action(VehicleControlId.HVAC_TEMPERATURE_INCREASE, "Température +", "Temperature +"),
            action(VehicleControlId.HVAC_TEMPERATURE_DECREASE, "Température −", "Temperature −"),
            action(VehicleControlId.HVAC_AC_ON, "Climatisation ON", "Air conditioning on"),
            action(VehicleControlId.HVAC_AC_OFF, "Climatisation OFF", "Air conditioning off"),
            action(VehicleControlId.HVAC_RECIRCULATE, "Recyclage de l'air", "Recirculate",
                conditionFr = "Indisponible en modes désembuage et dégivrage avant ; vérifier le mode HVAC réel.",
                conditionEn = "Unavailable in front defog/defrost; confirm actual HVAC mode."),
            action(VehicleControlId.HVAC_FRESH_AIR, "Air extérieur", "Fresh air"),
            action(VehicleControlId.HVAC_VENT_FACE, "Air vers visage", "Air to face"),
            action(VehicleControlId.HVAC_VENT_FACE_FLOOR, "Air visage + pieds", "Air to face and floor"),
            action(VehicleControlId.HVAC_VENT_FLOOR, "Air vers pieds", "Air to floor"),
            action(VehicleControlId.HVAC_DEFOG_WINDSHIELD_FLOOR, "Désembuage avant (pare-brise + pieds)",
                "Front defog (windshield + floor)", conditionFr = defoggingFr, conditionEn = defoggingEn),
            action(VehicleControlId.HVAC_DEFROST_WINDSHIELD, "Dégivrage avant (pare-brise)",
                "Front defrost (windshield)", conditionFr = defoggingFr, conditionEn = defoggingEn),
            action(VehicleControlId.HVAC_REAR_DEFOG_ON, "Dégivrage arrière ON", "Rear defog on",
                VehicleControlTarget.REAR_DEFOG_CIRCUIT,
                "Bouton HVAC vers circuit de dégivrage arrière ; relais/BCM à identifier avant écriture.",
                "HVAC switch to rear-defog circuit; identify relay/BCM path before any write."),
            action(VehicleControlId.HVAC_REAR_DEFOG_OFF, "Dégivrage arrière OFF", "Rear defog off",
                VehicleControlTarget.REAR_DEFOG_CIRCUIT,
                "Arrêt du dégivrage arrière : retrouver le service OEM et vérifier le retour normal.",
                "Rear-defog off: identify OEM service and verify return to normal."),
            action(VehicleControlId.HVAC_HEATED_SEAT_DRIVER, "Siège conducteur chauffant", "Driver heated seat",
                VehicleControlTarget.SEAT_HEATING,
                "Selon équipement ; vérifier l'option et le calculateur dédié.",
                "If equipped; verify option and separate controller."),
            action(VehicleControlId.HVAC_HEATED_SEAT_PASSENGER, "Siège passager chauffant", "Passenger heated seat",
                VehicleControlTarget.SEAT_HEATING,
                "Selon équipement ; vérifier l'option et le calculateur dédié.",
                "If equipped; verify option and separate controller.")
        )
    }
}
