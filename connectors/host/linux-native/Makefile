# CamaroDiag Linux native bridge: C++20 for product and tests.
CXX ?= c++
CXXFLAGS ?= -O2 -g
CPPFLAGS ?=
LDFLAGS ?=
LDLIBS ?= -lcrypto
UPDATE_LIBS = -lcurl
JOURNAL_LIBS = -lsqlite3
TLS_LIBS = -lssl -pthread
ZIP_LIBS = -lz
KNOWLEDGE_LIBS = -lzstd
CXXSTRICT = -std=c++20 -Wall -Wextra -Wpedantic -Werror -D_FILE_OFFSET_BITS=64
INCLUDES = -Iinclude -I../../firmware/shared
TARGET = camarodiag-native

# Product version comes from the repository root for local and release builds.
VERSION_FILE = ../../../version.properties
VERSION_PREFIX = $(shell sed -n 's/^VERSION_PREFIX=//p' $(VERSION_FILE) | head -n 1 | tr -d '\\r')
VERSION_PATCH = $(shell sed -n 's/^VERSION_PATCH=//p' $(VERSION_FILE) | head -n 1 | tr -d '\\r')
CAMARODIAG_VERSION = $(VERSION_PREFIX).$(VERSION_PATCH)
VERSION_CPPFLAGS = -DCAMARODIAG_VERSION=\\\"$(CAMARODIAG_VERSION)\\\"
ifeq ($(shell printf '%s\\n' '$(CAMARODIAG_VERSION)' | grep -Eq '^[0-9]+\\.[0-9]+\\.[0-9]+$' && echo valid),)
$(error Invalid or missing CamaroDiag product version in $(VERSION_FILE))
endif

CXX_SOURCES = src/socketcan_passive_capture.cpp src/qualified_physical.cpp src/knowledge_native.cpp src/knowledge_native_network.cpp src/knowledge_native_cache.cpp src/knowledge_native_search.cpp src/gmlan_identity.cpp src/gmlan_identity_cli.cpp src/recovery_history.cpp src/recovery_report_inspection.cpp src/recovery_bundle.cpp src/recovery_journal.cpp src/doip_stream.cpp src/doip_session.cpp src/doip_wire.cpp src/doip_uds.cpp src/doip_dtc.cpp src/doip_inventory.cpp src/doip_discovery.cpp src/doip_discovery_cli.cpp src/doip_archive.cpp src/doip_archive_write.cpp src/doip_archive_scope.cpp src/connector_tls_reference.cpp src/programming_journal.cpp src/offline_backup.cpp src/connector_checkpoint.cpp src/offline_memory.cpp src/connector_discovery.cpp src/connector_discovery_cli.cpp src/linux_debug_catalog.cpp src/linux_debug_auth.cpp src/linux_debug_cli.cpp src/linux_release_catalog.cpp src/linux_release_check.cpp src/j1979_pid_availability.cpp src/j1979_elm_monitor_evidence.cpp src/j1979_mode06_review.cpp src/j1979_mode06_physical.cpp src/native_evidence_io.cpp src/j1979_legacy_live_journal.cpp src/j1979_live_evidence.cpp src/j1979_cl1_scalar.cpp src/j1979_cl1_projection.cpp src/j1979_live_export.cpp src/j1979_network_journal_history.cpp src/j1979_network_journal_read.cpp src/j1979_network_journal.cpp src/j1979_socket_campaign_wire.cpp src/j1979_socket_campaign_storage.cpp src/j1979_socket_campaign.cpp src/j1979_native_live_comparison.cpp src/j1979_native_live_projection.cpp src/j1979_legacy_historical_binding.cpp src/j1979_legacy_mutation_history.cpp src/j1979_cf1_history.cpp src/j1979_cj1_history.cpp src/j1979_live_comparison.cpp src/j1979_live_history.cpp src/j1979_live_history_transport.cpp src/j1979_can_freeze_history.cpp src/j1979_legacy_freeze_history.cpp src/j1979_historical_freeze.cpp src/j1979_legacy_scan_history.cpp src/j1979_legacy_scan_history_summary.cpp src/j1979_native_live_inspection.cpp src/j1979_native_can_inspection.cpp src/j1979_historical_can_derived.cpp src/j1979_historical_can_summary.cpp src/j1979_historical_can_plan.cpp src/j1979_network_history.cpp src/j1979_legacy_discovery_binding.cpp src/j1979_legacy_discovery_history.cpp src/main.cpp src/j1979_legacy_journal.cpp src/j1979_host_freeze.cpp src/j1979_elm_can_campaign_wire.cpp src/j1979_elm_can_campaign.cpp src/j1979_elm_can_journal.cpp src/j1979_elm_can_trace_wire.cpp src/j1979_elm_can_trace.cpp src/j1979_elm_can_report.cpp src/j1979_elm_can_session.cpp src/j1979_elm_can_decode.cpp src/j1979_host_maintenance_report.cpp src/j1979_host_maintenance_elm.cpp src/j1979_host_maintenance_socket.cpp src/j1979_host_maintenance_storage.cpp src/native_json.cpp src/j1979_catalogue_report.cpp src/j1979_catalogue_projection.cpp src/j1979_catalogue.cpp src/j1979_catalogue_exact.cpp src/j1979_legacy_shape.cpp src/j1979_legacy_info.cpp src/j1979_legacy_monitor.cpp src/j1979_legacy_report.cpp src/j1979_legacy_mutation_report.cpp src/j1979_can_history_report.cpp src/j1979_can_history.cpp src/j1979_legacy_mutation_inspection.cpp src/j1979_legacy_mutation_parse.cpp src/j1979_legacy_mutation.cpp src/j1979_legacy_scan_wire.cpp src/j1979_legacy_scan.cpp src/j1979_discovery.cpp src/j1979_elm.cpp src/j1979_legacy_freeze_report.cpp src/j1979_legacy_freeze_wire.cpp src/j1979_legacy_freeze_acquire.cpp src/j1979_legacy_freeze.cpp src/j1979_legacy_live_wire.cpp src/j1979_legacy_live_report.cpp src/j1979_legacy_live.cpp src/j1979_legacy_live_plan.cpp src/j1979_legacy_identity.cpp src/j1979_legacy_freeze_plan.cpp src/j1979_legacy.cpp src/j1979_cu1.cpp src/j1979_cj1.cpp src/j1979_cu45_report.cpp src/j1979_cu45_serial.cpp src/j1979_cu45_session.cpp src/j1979_cu45.cpp src/j1979_cm1.cpp src/cf1_usb.cpp src/cf1.cpp src/cf1_complete.cpp src/cf1_crypto.cpp src/cl1.cpp src/cl1_crypto.cpp src/j1979_policy.cpp src/j1979_monitor_scaling.cpp src/j1979_vehicle_info.cpp src/j1979_mode09_data_review.cpp src/j1979_mode09_physical_data.cpp src/j1979_mode09_data.cpp src/j1979_mode09_availability.cpp src/j1979_mode09_review.cpp src/j1979_mode09_physical.cpp src/j1979_socketcan_bitrate.cpp src/j1979_mode09_socket_cli.cpp src/j1979_measurement.cpp src/j1979_projection.cpp src/j1979_status.cpp src/j1979_multi.cpp src/j1979_context.cpp src/j1979_can_network_report.cpp src/j1979_can_network_socket.cpp src/j1979_can_network_scan.cpp src/j1979_can_network.cpp src/j1979_can.cpp src/j1979_live.cpp src/j1979_isotp.cpp src/j1979_can_cli.cpp
CXX_OBJECTS = $(patsubst src/%.cpp,build/%.o,$(CXX_SOURCES))
DECODER_OBJECTS = build/j1979_projection.o build/j1979_status.o build/j1979_multi.o build/j1979_context.o build/j1979_monitor_scaling.o build/j1979_vehicle_info.o build/j1979_measurement.o

.PHONY: all clean test test-j1979-cli-parse check-recovery-cli install install-compat-cli deb gui install-gui deb-gui
all: $(TARGET)

build:
	mkdir -p $@

build/knowledge_native.o: src/knowledge_native.cpp $(wildcard build/knowledge_build_key.generated.hpp) | build
	$(CXX) $(CPPFLAGS) $(VERSION_CPPFLAGS) $(INCLUDES) -Ibuild $(CXXFLAGS) $(CXXSTRICT) -c $< -o $@

build/%.o: src/%.cpp | build
	$(CXX) $(CPPFLAGS) $(VERSION_CPPFLAGS) $(INCLUDES) $(CXXFLAGS) $(CXXSTRICT) -c $< -o $@

build/main.o build/test_flexfuel_cross_os.o: include/flexfuel_cross_os.hpp include/native_evidence_io.hpp
build/main.o: include/e39_diagnostic_dispatch.hpp
build/main.o build/test_vat_numeric.o: include/vat_numeric_review.hpp include/native_json.hpp
build/test_qualified_transactions.o: include/qualified_transactions.hpp ../../../tools/ecm-lab/synthetic_ecu.hpp
build/j1979_isotp.o: include/qualified_socket_internal.hpp include/qualified_transactions.hpp
build/socketcan_passive_capture.o: include/j1979_socketcan_bitrate.hpp include/native_evidence_io.hpp
build/qualified_physical.o: include/qualified_physical.hpp include/qualified_socket_internal.hpp include/qualified_transactions.hpp include/native_evidence_io.hpp include/native_json.hpp include/j1979_socketcan_bitrate.hpp

build/test_%.o: tests/test_%.cpp | build
	$(CXX) $(CPPFLAGS) $(VERSION_CPPFLAGS) $(INCLUDES) $(CXXFLAGS) $(CXXSTRICT) -c $< -o $@

$(TARGET): $(CXX_OBJECTS)
	$(CXX) $(CXXFLAGS) $(CXXSTRICT) $^ $(LDFLAGS) $(TLS_LIBS) $(LDLIBS) $(UPDATE_LIBS) $(JOURNAL_LIBS) $(ZIP_LIBS) $(KNOWLEDGE_LIBS) -o $@

test: $(TARGET) test-qualified-transactions test-vat-numeric test-flexfuel-cross-os test-knowledge-native test-gmlan-identity test-doip-wire test-recovery-journal test-doip-archive test-connector-tls-reference test-programming-journal test-offline-backup test-connector-checkpoint test-offline-memory test-connector-discovery test-linux-debug-catalog test-linux-release-catalog test-j1979-pid-availability test-j1979-elm-monitor-evidence test-j1979-mode06-review test-j1979-mode06-physical test-j1979-socketcan-bitrate test-j1979-mode09-data-review test-j1979-mode09-physical-data test-j1979-mode09-data test-j1979-mode09-physical test-j1979-mode09-review test-j1979-mode09-availability test-native-evidence-io test-j1979-desktop-process test-j1979-desktop-commands test-j1979-network-journal test-j1979-socket-campaign test-j1979-legacy-mutation-history test-j1979-historical-live test-j1979-historical-freeze test-j1979-legacy-scan-history test-j1979-native-can-inspection test-j1979-historical-can-network test-j1979-historical-can-plan test-native-json-report test-j1979-network-history test-j1979-legacy-discovery-history test-j1979-can-history test-j1979-elm-campaign test-j1979-elm-journal test-j1979-legacy-decoding test-j1979-legacy-journal test-j1979-host-freeze test-j1979-elm-can test-j1979-host-maintenance test-j1979-catalogue test-j1979-can-network test-j1979-legacy-mutation test-j1979-legacy-live test-j1979-legacy-freeze test-j1979-legacy-scan test-j1979-legacy test-j1979-projection test-cu1 test-j1979-cj1 test-j1979-cm1 test-j1979-context test-j1979-measurement test-j1979-monitor test-j1979-vehicle-info test-j1979-native-c test-cf1 test-cu2 test-cu3 test-j1979-can test-j1979-isotp test-j1979-live test-j1979-cl1 test-j1979-cli-parse
	./test-qualified-transactions
	./test-vat-numeric
	./test-flexfuel-cross-os
	./test-knowledge-native
	./test-recovery-journal ./$(TARGET)
	./test-linux-debug-catalog
	./test-linux-release-catalog
	./test-j1979-pid-availability
	./test-j1979-elm-monitor-evidence
	./test-j1979-mode09-data-review
	./test-j1979-socketcan-bitrate
	./test-j1979-mode06-review
	./test-j1979-mode06-physical
	./test-j1979-mode09-physical-data
	./test-j1979-mode09-data
	./test-j1979-mode09-physical
	./test-j1979-mode09-review
	./test-j1979-mode09-availability
	./test-native-evidence-io
	./test-j1979-desktop-process
	./test-j1979-desktop-process --legacy-startup ./$(TARGET)
	./test-j1979-desktop-commands
	./test-j1979-network-journal
	./test-j1979-socket-campaign
	./test-j1979-historical-live
	./test-j1979-historical-freeze
	./test-j1979-legacy-mutation-history
	./test-j1979-legacy-scan-history
	./test-j1979-native-can-inspection
	./test-j1979-historical-can-network
	./test-j1979-historical-can-plan
	./test-native-json-report
	./test-j1979-network-history
	./test-j1979-legacy-discovery-history
	./test-j1979-can-history
	./test-j1979-elm-campaign
	./test-j1979-elm-journal
	./test-j1979-legacy-decoding
	./test-j1979-legacy-journal
	./test-j1979-host-freeze
	./test-j1979-elm-can
	./test-j1979-host-maintenance
	./test-j1979-catalogue
	./test-j1979-can-network
	./test-j1979-legacy-mutation
	./test-j1979-legacy-live
	./test-j1979-legacy-freeze
	./test-j1979-legacy-scan
	./test-j1979-legacy
	./test-j1979-projection
	./test-cu1
	./test-j1979-cj1
	./test-j1979-cm1
	./test-j1979-context
	./test-j1979-measurement
	./test-j1979-monitor
	./test-j1979-vehicle-info
	./test-gmlan-identity
	./test-j1979-native-c
	./test-cf1
	./test-doip-wire ./$(TARGET)
	./test-doip-archive ./$(TARGET)
	sh tests/test_connector_tls_reference.sh ./test-connector-tls-reference
	./test-programming-journal
	./test-offline-backup
	./test-connector-checkpoint
	./test-offline-memory
	./test-connector-discovery
	./test-cu2
	./test-cu3
	./test-j1979-can
	./test-j1979-isotp
	./test-j1979-live
	./test-j1979-cl1

test-j1979-cli-parse: $(TARGET) test-j1979-cj1 test-j1979-historical-can-network test-j1979-legacy-scan-history test-cf1 test-j1979-historical-freeze test-j1979-can-history test-j1979-legacy-mutation-history test-j1979-historical-live test-j1979-cl1 test-j1979-socket-campaign test-j1979-legacy-live test-j1979-legacy-freeze test-j1979-cm1 test-j1979-legacy-mutation test-programming-journal
	sh tests/test_j1979_cli_parse.sh ./$(TARGET) ./test-j1979-cj1 ./test-j1979-historical-can-network ./test-j1979-legacy-scan-history ./test-cf1 ./test-j1979-historical-freeze ./test-j1979-can-history ./test-j1979-legacy-mutation-history ./test-j1979-historical-live ./test-j1979-cl1 ./test-j1979-socket-campaign ./test-j1979-legacy-live ./test-j1979-legacy-freeze ./test-j1979-cm1 ./test-j1979-legacy-mutation ./test-programming-journal

test-qualified-transactions: build/test_qualified_transactions.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-vat-numeric: build/test_vat_numeric.o build/native_json.o
	$(CXX) $(LDFLAGS) $^ $(ZIP_LIBS) $(LDLIBS) -o $@

test-flexfuel-cross-os: build/test_flexfuel_cross_os.o build/native_evidence_io.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-native-evidence-io: build/test_native_evidence_io.o build/native_evidence_io.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-historical-live: build/j1979_live_comparison.o build/test_j1979_historical_live.o build/j1979_live_history.o build/j1979_live_history_transport.o build/j1979_can_freeze_history.o build/j1979_legacy_freeze_history.o build/j1979_historical_freeze.o build/j1979_can.o build/j1979_legacy_scan_history.o build/j1979_legacy_scan_history_summary.o build/j1979_legacy_info.o build/j1979_legacy_identity.o build/j1979_legacy_shape.o build/j1979_legacy_monitor.o build/j1979_legacy.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_historical_can_derived.o build/native_json.o build/j1979_policy.o $(DECODER_OBJECTS) build/j1979_catalogue.o build/j1979_catalogue_exact.o build/j1979_catalogue_projection.o build/j1979_catalogue_report.o build/cf1.o build/cf1_complete.o build/cl1.o build/j1979_legacy_live_wire.o build/j1979_legacy_live.o build/j1979_legacy_live_plan.o build/j1979_legacy_journal.o build/j1979_legacy_scan.o build/j1979_legacy_scan_wire.o build/j1979_legacy_freeze.o build/j1979_legacy_freeze_wire.o build/j1979_native_live_projection.o build/j1979_native_live_inspection.o build/j1979_elm_can_campaign.o build/j1979_elm_can_campaign_wire.o build/j1979_elm_can_trace.o build/j1979_elm_can_trace_wire.o build/j1979_elm_can_session.o build/j1979_elm_can_decode.o build/j1979_live.o build/j1979_live_evidence.o build/j1979_cl1_projection.o build/j1979_socket_campaign.o build/j1979_socket_campaign_wire.o build/j1979_socket_campaign_storage.o build/j1979_isotp.o build/j1979_native_live_comparison.o build/j1979_live_export.o build/j1979_cf1_history.o build/j1979_legacy_live_report.o
	$(CXX) $(CXXFLAGS) $^ -o $@ $(LDLIBS)

test-j1979-historical-freeze: build/test_j1979_historical_freeze.o build/j1979_cf1_history.o build/cf1.o build/cf1_complete.o build/j1979_can_freeze_history.o build/j1979_legacy_freeze_history.o build/j1979_historical_freeze.o build/j1979_can.o build/j1979_legacy_scan_history.o build/j1979_legacy_scan_history_summary.o build/j1979_legacy_info.o build/j1979_legacy_identity.o build/j1979_legacy_shape.o build/j1979_legacy_monitor.o build/j1979_legacy.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_historical_can_derived.o build/native_json.o build/j1979_policy.o $(DECODER_OBJECTS) build/j1979_legacy_freeze.o build/j1979_legacy_freeze_wire.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-legacy-mutation-history: build/test_j1979_legacy_mutation_history.o build/j1979_legacy_mutation_history.o build/j1979_legacy_scan_history.o build/j1979_legacy_scan_history_summary.o build/j1979_legacy_info.o build/j1979_legacy_identity.o build/j1979_legacy_shape.o build/j1979_legacy_monitor.o build/j1979_legacy.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_historical_can_derived.o build/native_json.o build/j1979_policy.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) -o $@ $^ $(LDLIBS)

test-j1979-legacy-scan-history: build/j1979_legacy_discovery_history.o build/j1979_legacy_historical_binding.o build/test_j1979_legacy_scan_history.o build/j1979_legacy_scan_history.o build/j1979_legacy_scan_history_summary.o build/j1979_legacy_info.o build/j1979_legacy_identity.o build/j1979_legacy_shape.o build/j1979_legacy_monitor.o build/j1979_legacy.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_historical_can_derived.o build/native_json.o build/j1979_policy.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-native-can-inspection: build/test_j1979_native_can_inspection.o build/j1979_native_can_inspection.o build/native_json.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o build/j1979_network_history.o build/j1979_can_network.o build/j1979_can_network_report.o build/j1979_historical_can_plan.o build/j1979_historical_can_summary.o build/j1979_historical_can_derived.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-historical-can-plan: build/test_j1979_historical_can_plan.o build/j1979_historical_can_plan.o build/j1979_historical_can_summary.o build/j1979_historical_can_derived.o $(DECODER_OBJECTS) build/native_json.o build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-native-json-report: build/test_native_json_report.o build/native_json.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-network-history: build/test_j1979_network_history.o build/j1979_network_history.o build/j1979_can_network.o build/j1979_can_network_report.o build/j1979_historical_can_plan.o build/j1979_historical_can_summary.o build/j1979_historical_can_derived.o $(DECODER_OBJECTS) build/j1979_policy.o build/native_json.o build/j1979_native_can_inspection.o build/j1979_can.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-historical-can-network: build/test_j1979_historical_can_network.o build/j1979_network_history.o build/j1979_can_network.o build/j1979_can_network_report.o build/j1979_historical_can_plan.o build/j1979_historical_can_summary.o build/j1979_historical_can_derived.o $(DECODER_OBJECTS) build/j1979_policy.o build/native_json.o build/j1979_native_can_inspection.o build/j1979_can.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-legacy-discovery-history: build/test_j1979_legacy_discovery_history.o build/j1979_legacy_discovery_history.o build/native_json.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-legacy-decoding: build/test_j1979_legacy_decoding.o build/j1979_legacy_shape.o build/j1979_legacy_info.o build/j1979_legacy_monitor.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o $(DECODER_OBJECTS) build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-legacy-journal: build/j1979_legacy_live_journal.o build/j1979_legacy_live_report.o build/native_json.o build/test_j1979_legacy_journal.o build/j1979_legacy_journal.o build/j1979_legacy_scan.o build/j1979_legacy_shape.o build/j1979_legacy_info.o build/j1979_legacy_scan_wire.o build/j1979_legacy_freeze.o build/j1979_legacy_freeze_wire.o build/j1979_legacy_live.o build/j1979_legacy_live_wire.o build/j1979_legacy_live_plan.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_legacy.o build/j1979_elm.o $(DECODER_OBJECTS) build/j1979_policy.o build/j1979_legacy_report.o build/j1979_legacy_freeze_report.o build/j1979_legacy_monitor.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-host-freeze: build/test_j1979_host_freeze.o build/j1979_elm_can_trace.o build/j1979_elm_can_trace_wire.o build/j1979_host_freeze.o build/j1979_elm_can_session.o build/j1979_elm_can_decode.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/cf1.o build/cf1_complete.o build/j1979_isotp.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-can-history: build/test_j1979_can_history.o build/j1979_can_history.o build/j1979_can_history_report.o build/native_json.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-elm-campaign: build/j1979_native_live_projection.o build/j1979_native_live_inspection.o build/native_json.o build/test_j1979_elm_campaign.o build/j1979_elm_can_campaign.o build/j1979_elm_can_campaign_wire.o build/j1979_elm_can_trace.o build/j1979_elm_can_trace_wire.o build/j1979_elm_can_session.o build/j1979_elm_can_decode.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_can.o build/j1979_live.o $(DECODER_OBJECTS) build/j1979_policy.o build/cf1.o build/cf1_complete.o build/j1979_live_evidence.o build/j1979_cl1_projection.o build/cl1.o build/j1979_socket_campaign.o build/j1979_socket_campaign_wire.o build/j1979_socket_campaign_storage.o build/j1979_isotp.o build/j1979_catalogue.o build/j1979_catalogue_exact.o build/j1979_catalogue_projection.o build/j1979_catalogue_report.o build/j1979_legacy_live_wire.o build/j1979_legacy_live.o build/j1979_legacy_live_plan.o build/j1979_legacy_journal.o build/j1979_legacy_scan.o build/j1979_legacy_shape.o build/j1979_legacy_info.o build/j1979_legacy_scan_wire.o build/j1979_legacy_freeze.o build/j1979_legacy_freeze_wire.o build/j1979_native_live_comparison.o build/j1979_live_export.o build/j1979_cf1_history.o build/j1979_historical_freeze.o build/j1979_can_freeze_history.o build/j1979_legacy_freeze_history.o build/j1979_live_history.o build/j1979_live_history_transport.o build/j1979_legacy_scan_history.o build/j1979_legacy_scan_history_summary.o build/j1979_legacy_monitor.o build/j1979_historical_can_derived.o build/j1979_legacy_live_report.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-elm-monitor-evidence: build/j1979_pid_availability.o build/j1979_elm_can_trace.o build/j1979_elm_can_session.o build/j1979_elm_can_decode.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o build/cf1.o build/cf1_complete.o build/test_j1979_elm_monitor_evidence.o build/j1979_elm_monitor_evidence.o build/j1979_mode06_review.o build/j1979_mode06_physical.o build/j1979_mode09_review.o build/j1979_mode09_physical.o build/j1979_mode09_availability.o build/j1979_mode09_data_review.o build/j1979_mode09_data.o build/native_json.o build/native_evidence_io.o build/j1979_mode09_physical_data.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-elm-journal: build/test_j1979_elm_journal.o build/j1979_elm_can_journal.o build/j1979_elm_can_trace.o build/j1979_elm_can_trace_wire.o build/j1979_elm_can_session.o build/j1979_elm_can_decode.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o build/cf1.o build/cf1_complete.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-elm-can: build/test_j1979_elm_can.o build/j1979_elm_can_decode.o build/j1979_elm_can_session.o build/j1979_elm_can_report.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o build/j1979_elm_can_trace.o build/j1979_elm_can_trace_wire.o build/cf1.o build/cf1_complete.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-host-maintenance: build/test_j1979_host_maintenance.o build/j1979_elm_can_trace.o build/j1979_elm_can_trace_wire.o build/j1979_host_maintenance_elm.o build/j1979_elm_can_session.o build/j1979_elm_can_decode.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_host_maintenance_storage.o build/j1979_host_maintenance_socket.o build/j1979_socketcan_bitrate.o build/j1979_host_maintenance_report.o build/j1979_cm1.o build/j1979_isotp.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o build/native_json.o build/cf1.o build/cf1_complete.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-catalogue: build/test_j1979_catalogue.o build/native_json.o build/j1979_catalogue.o build/j1979_catalogue_exact.o build/j1979_catalogue_projection.o build/j1979_catalogue_report.o build/cf1.o build/cf1_complete.o build/cl1.o build/j1979_legacy_live_wire.o build/j1979_legacy_live.o build/j1979_legacy_live_plan.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_legacy.o build/j1979_elm.o $(DECODER_OBJECTS) build/j1979_policy.o build/j1979_legacy_journal.o build/j1979_legacy_scan.o build/j1979_legacy_shape.o build/j1979_legacy_info.o build/j1979_legacy_scan_wire.o build/j1979_legacy_freeze.o build/j1979_legacy_freeze_wire.o build/j1979_native_live_projection.o build/j1979_native_live_inspection.o build/j1979_elm_can_campaign.o build/j1979_elm_can_campaign_wire.o build/j1979_elm_can_trace.o build/j1979_elm_can_trace_wire.o build/j1979_elm_can_session.o build/j1979_elm_can_decode.o build/j1979_can.o build/j1979_live.o build/j1979_live_evidence.o build/j1979_cl1_projection.o build/j1979_socket_campaign.o build/j1979_socket_campaign_wire.o build/j1979_socket_campaign_storage.o build/j1979_isotp.o build/j1979_native_live_comparison.o build/j1979_live_export.o build/j1979_live_comparison.o build/j1979_live_history.o build/j1979_live_history_transport.o build/j1979_can_freeze_history.o build/j1979_legacy_freeze_history.o build/j1979_historical_freeze.o build/j1979_legacy_scan_history.o build/j1979_legacy_scan_history_summary.o build/j1979_legacy_monitor.o build/j1979_historical_can_derived.o build/j1979_cf1_history.o build/j1979_legacy_live_report.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-can-network: build/test_j1979_can_network.o build/j1979_can_network.o build/j1979_can_network_report.o build/j1979_can_network_scan.o build/j1979_can_network_socket.o build/j1979_isotp.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-legacy-mutation: build/test_j1979_legacy_mutation.o build/j1979_legacy_mutation_inspection.o build/j1979_legacy_mutation_parse.o build/native_json.o build/j1979_legacy_mutation.o build/j1979_legacy_mutation_report.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_legacy.o build/j1979_elm.o build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-legacy-live: build/test_j1979_legacy_live.o build/j1979_legacy_live_plan.o build/j1979_legacy_live.o build/j1979_legacy_live_report.o build/j1979_legacy_live_wire.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o $(DECODER_OBJECTS) build/j1979_policy.o build/j1979_legacy_live_journal.o build/native_json.o build/j1979_legacy_journal.o build/j1979_legacy_scan.o build/j1979_legacy_shape.o build/j1979_legacy_info.o build/j1979_legacy_scan_wire.o build/j1979_legacy_freeze.o build/j1979_legacy_freeze_wire.o build/j1979_legacy_report.o build/j1979_legacy_freeze_report.o build/j1979_legacy_monitor.o build/j1979_live_comparison.o build/j1979_live_history.o build/j1979_live_history_transport.o build/j1979_can_freeze_history.o build/j1979_legacy_freeze_history.o build/j1979_historical_freeze.o build/j1979_can.o build/j1979_legacy_scan_history.o build/j1979_legacy_scan_history_summary.o build/j1979_historical_can_derived.o build/j1979_catalogue.o build/j1979_catalogue_exact.o build/j1979_catalogue_projection.o build/j1979_catalogue_report.o build/cf1.o build/cf1_complete.o build/cl1.o build/j1979_native_live_projection.o build/j1979_native_live_inspection.o build/j1979_elm_can_campaign.o build/j1979_elm_can_campaign_wire.o build/j1979_elm_can_trace.o build/j1979_elm_can_trace_wire.o build/j1979_elm_can_session.o build/j1979_elm_can_decode.o build/j1979_live.o build/j1979_live_evidence.o build/j1979_cl1_projection.o build/j1979_socket_campaign.o build/j1979_socket_campaign_wire.o build/j1979_socket_campaign_storage.o build/j1979_isotp.o build/j1979_native_live_comparison.o build/j1979_live_export.o build/j1979_cf1_history.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-legacy-freeze: build/test_j1979_legacy_freeze.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_legacy_freeze.o build/j1979_legacy_shape.o build/j1979_legacy_freeze_acquire.o build/j1979_legacy_freeze_wire.o build/j1979_legacy_freeze_report.o build/j1979_legacy.o build/j1979_elm.o $(DECODER_OBJECTS) build/j1979_policy.o build/j1979_legacy_freeze_history.o build/j1979_historical_freeze.o build/j1979_can_freeze_history.o build/j1979_cf1_history.o build/cf1.o build/cf1_complete.o build/j1979_can.o build/j1979_legacy_scan_history.o build/j1979_legacy_scan_history_summary.o build/j1979_legacy_info.o build/j1979_legacy_monitor.o build/j1979_historical_can_derived.o build/native_json.o build/j1979_legacy_live_journal.o build/j1979_legacy_live_report.o build/j1979_legacy_journal.o build/j1979_legacy_scan.o build/j1979_legacy_scan_wire.o build/j1979_legacy_live.o build/j1979_legacy_live_wire.o build/j1979_legacy_live_plan.o build/j1979_legacy_report.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-legacy-scan: build/test_j1979_legacy_scan.o build/j1979_legacy_discovery_binding.o build/j1979_legacy_discovery_history.o build/native_json.o build/j1979_legacy_scan_wire.o build/j1979_legacy_scan.o build/j1979_legacy_shape.o build/j1979_legacy_info.o build/j1979_legacy_report.o build/j1979_legacy_monitor.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_policy.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-legacy: build/test_j1979_legacy.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_discovery.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-projection: build/test_j1979_projection.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ -o $@

test-cu1: build/test_j1979_cu1.o build/j1979_cu1.o build/j1979_cj1.o build/j1979_policy.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-cj1: build/j1979_cj1_history.o build/j1979_historical_can_derived.o build/native_json.o build/test_j1979_cj1.o build/j1979_cj1.o build/j1979_policy.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-cm1: build/test_j1979_cm1.o build/j1979_cm1.o build/j1979_cu45.o build/j1979_cu45_session.o build/j1979_cu45_report.o build/native_json.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-context: build/test_j1979_context.o build/j1979_context.o build/j1979_status.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-measurement: build/test_j1979_measurement.o build/j1979_measurement.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-gmlan-identity: build/test_gmlan_identity.o build/gmlan_identity.o build/j1979_policy.o build/native_evidence_io.o
	$(CXX) $(CXXFLAGS) $(CXXSTRICT) $^ $(LDFLAGS) -o $@ $(LDLIBS)

test-j1979-vehicle-info: build/test_j1979_vehicle_info.o build/j1979_vehicle_info.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-monitor: build/test_j1979_monitor_scaling.o build/j1979_monitor_scaling.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-native-c: build/test_j1979_native_c.o build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-cf1: build/test_cf1.o build/cf1.o build/cf1_complete.o build/j1979_cf1_history.o build/j1979_historical_freeze.o build/j1979_can_freeze_history.o build/j1979_legacy_freeze_plan.o build/j1979_legacy_identity.o build/j1979_legacy.o build/j1979_elm.o build/j1979_policy.o build/j1979_can.o build/native_json.o $(DECODER_OBJECTS) build/j1979_legacy_shape.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-cu3: build/test_cu3.o build/cl1_crypto.o build/cl1.o build/cf1.o build/cf1_crypto.o build/cf1_usb.o build/j1979_cu1.o build/j1979_cj1.o build/j1979_policy.o build/native_evidence_io.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -pthread -o $@

test-doip-archive: build/test_doip_archive.o build/doip_archive_write.o build/doip_archive.o build/doip_archive_scope.o build/native_evidence_io.o build/native_json.o
	$(CXX) $(LDFLAGS) -o $@ $^ $(LDLIBS) $(ZIP_LIBS)

test-connector-tls-reference: build/test_connector_tls_reference.o build/connector_tls_reference.o
	$(CXX) $(LDFLAGS) -o $@ $^ $(TLS_LIBS) $(LDLIBS)

test-programming-journal: build/test_programming_journal.o build/programming_journal.o
	$(CXX) $(LDFLAGS) -o $@ $^ $(JOURNAL_LIBS)

test-offline-backup: build/test_offline_backup.o build/offline_backup.o build/native_evidence_io.o build/native_json.o
	$(CXX) $(LDFLAGS) -o $@ $^ $(LDLIBS)

test-connector-checkpoint: build/test_connector_checkpoint.o build/connector_checkpoint.o build/native_evidence_io.o build/native_json.o
	$(CXX) $(LDFLAGS) -o $@ $^ $(LDLIBS)

test-offline-memory: build/test_offline_memory.o build/offline_memory.o build/native_evidence_io.o
	$(CXX) $(LDFLAGS) -o $@ $^ $(LDLIBS)

test-connector-discovery: build/test_connector_discovery.o build/connector_discovery.o build/connector_discovery_cli.o build/native_json.o
	$(CXX) $(LDFLAGS) -o $@ $^

test-cu2: build/test_cu2.o build/cf1.o build/cf1_crypto.o build/cf1_usb.o build/cl1_crypto.o build/cl1.o build/j1979_cu1.o build/j1979_cj1.o build/j1979_policy.o build/native_evidence_io.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -pthread -o $@

test-j1979-can: build/test_j1979_can.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-isotp: build/test_j1979_isotp.o build/j1979_isotp.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-desktop-process: build/test_j1979_desktop_process.o build/j1979_desktop_process.o build/j1979_desktop_commands.o build/j1979_can_network.o build/j1979_can.o build/j1979_isotp.o build/j1979_policy.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -lutil -pthread -o $@

test-j1979-desktop-commands: build/test_j1979_desktop_commands.o build/j1979_desktop_commands.o build/native_evidence_io.o build/j1979_can_network.o build/j1979_can.o build/j1979_isotp.o build/j1979_policy.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-network-journal: build/test_j1979_network_journal.o build/j1979_network_journal.o build/j1979_network_journal_history.o build/j1979_network_journal_read.o build/j1979_socket_campaign.o build/j1979_socket_campaign_wire.o build/j1979_socket_campaign_storage.o build/j1979_network_history.o build/j1979_can_network.o build/j1979_can_network_report.o build/j1979_historical_can_plan.o build/j1979_historical_can_summary.o build/j1979_historical_can_derived.o build/j1979_native_can_inspection.o build/j1979_isotp.o build/j1979_can.o build/j1979_live.o build/native_json.o build/j1979_policy.o $(DECODER_OBJECTS)
	$(CXX) $(CXXFLAGS) $(CXXSTRICT) $^ $(LDFLAGS) $(LDLIBS) -o $@

test-j1979-socket-campaign: build/j1979_native_live_comparison.o build/j1979_live_export.o build/j1979_native_live_projection.o build/j1979_native_live_inspection.o build/test_j1979_socket_campaign.o build/j1979_socket_campaign.o build/j1979_socket_campaign_wire.o build/j1979_socket_campaign_storage.o build/j1979_isotp.o build/j1979_can.o build/j1979_live.o build/native_json.o build/j1979_policy.o $(DECODER_OBJECTS) build/j1979_live_evidence.o build/j1979_cl1_projection.o build/cl1.o build/cf1.o build/cf1_complete.o build/j1979_elm_can_campaign.o build/j1979_elm_can_campaign_wire.o build/j1979_elm_can_trace.o build/j1979_elm_can_trace_wire.o build/j1979_elm_can_session.o build/j1979_elm_can_decode.o build/j1979_legacy.o build/j1979_legacy_identity.o build/j1979_legacy_freeze_plan.o build/j1979_elm.o build/j1979_catalogue.o build/j1979_catalogue_exact.o build/j1979_catalogue_projection.o build/j1979_catalogue_report.o build/j1979_legacy_live_wire.o build/j1979_legacy_live.o build/j1979_legacy_live_plan.o build/j1979_legacy_journal.o build/j1979_legacy_scan.o build/j1979_legacy_shape.o build/j1979_legacy_info.o build/j1979_legacy_scan_wire.o build/j1979_legacy_freeze.o build/j1979_legacy_freeze_wire.o build/j1979_live_comparison.o build/j1979_live_history.o build/j1979_live_history_transport.o build/j1979_can_freeze_history.o build/j1979_legacy_freeze_history.o build/j1979_historical_freeze.o build/j1979_legacy_scan_history.o build/j1979_legacy_scan_history_summary.o build/j1979_legacy_monitor.o build/j1979_historical_can_derived.o build/j1979_cf1_history.o build/j1979_legacy_live_report.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-live: build/j1979_native_live_comparison.o build/j1979_native_live_projection.o build/test_j1979_live.o build/j1979_native_live_inspection.o build/native_json.o build/j1979_live.o build/j1979_can.o $(DECODER_OBJECTS) build/j1979_policy.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-j1979-cl1: build/j1979_cl1_scalar.o build/j1979_native_live_comparison.o build/test_j1979_cl1.o build/cl1.o build/cf1.o build/j1979_cl1_projection.o build/j1979_native_live_projection.o build/j1979_native_live_inspection.o build/native_json.o build/j1979_live.o build/j1979_can.o build/j1979_policy.o $(DECODER_OBJECTS)
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-linux-debug-catalog: build/test_linux_debug_catalog.o build/linux_debug_catalog.o build/native_json.o
	$(CXX) $(LDFLAGS) $^ -o $@

test-linux-release-catalog: build/test_linux_release_catalog.o build/linux_release_catalog.o build/native_json.o
	$(CXX) $(LDFLAGS) $^ -o $@

clean:
	rm -f test-gmlan-identity test-flexfuel-cross-os test-vat-numeric test-qualified-transactions
	rm -f test-doip-wire
	rm -f test-recovery-journal
	rm -f test-doip-archive
	rm -f test-connector-tls-reference
	rm -f test-programming-journal
	rm -f test-offline-backup
	rm -f test-connector-checkpoint
	rm -f test-offline-memory
	rm -f test-connector-discovery
	rm -f test-linux-debug-catalog test-linux-release-catalog
	rm -rf build
	rm -f test-j1979-pid-availability test-j1979-elm-monitor-evidence test-j1979-mode06-review test-j1979-mode06-physical test-j1979-socketcan-bitrate test-j1979-mode09-data-review test-j1979-mode09-physical-data test-j1979-mode09-data test-native-evidence-io $(TARGET) camarodiag-j1979-desktop test-j1979-desktop-process test-j1979-desktop-commands test-j1979-network-journal test-j1979-socket-campaign test-j1979-legacy-mutation-history test-j1979-historical-live test-j1979-historical-freeze test-j1979-legacy-scan-history test-j1979-native-can-inspection test-j1979-historical-can-network test-j1979-historical-can-plan test-native-json-report test-j1979-network-history test-j1979-legacy-discovery-history test-j1979-can-history test-j1979-elm-campaign test-j1979-elm-journal test-j1979-legacy-decoding test-j1979-legacy-journal test-j1979-host-freeze test-j1979-elm-can test-j1979-host-maintenance test-j1979-catalogue test-j1979-can-network test-j1979-legacy-mutation test-j1979-legacy-live test-j1979-legacy-freeze test-j1979-legacy-scan test-j1979-legacy test-j1979-projection test-cu1 test-j1979-cj1 test-j1979-cm1 test-j1979-context test-j1979-measurement test-j1979-monitor test-j1979-vehicle-info test-j1979-native-c test-cf1 test-cu2 test-cu3 test-j1979-can test-j1979-isotp test-j1979-live test-j1979-cl1

PREFIX ?= /usr/local
DESTDIR ?=

install: $(TARGET)
	install -d "$(DESTDIR)$(PREFIX)/bin"
	install -m 0755 "$(TARGET)" "$(DESTDIR)$(PREFIX)/bin/$(TARGET)"
	ln -sfn "$(TARGET)" "$(DESTDIR)$(PREFIX)/bin/camarodiagconnectors-j1979-clear"
	ln -sfn "$(TARGET)" "$(DESTDIR)$(PREFIX)/bin/camarodiagconnectors-j1979-evap"
	ln -sfn "$(TARGET)" "$(DESTDIR)$(PREFIX)/bin/camarodiagconnectors-j1979-live-native"
	ln -sfn "$(TARGET)" "$(DESTDIR)$(PREFIX)/bin/camarodiagconnectors-j1979-legacy-mutation"

# Opt-in while the Python package is still retained for parity verification.
# Never replace an existing Python launcher or an unrelated symlink.
install-compat-cli: install
	@set -eu; dir="$(DESTDIR)$(PREFIX)/bin"; \
	for name in camarodiagconnectors-j1979 camarodiagconnectors-j1979-legacy camarodiagconnectors-doip; do \
	    dest="$$dir/$$name"; \
	    if test -L "$$dest"; then \
	        test "$$(readlink "$$dest")" = "$(TARGET)" || { echo "Existing launcher: $$dest" >&2; exit 1; }; \
	    elif test -e "$$dest"; then echo "Existing launcher: $$dest" >&2; exit 1; fi; \
	done; \
	for name in camarodiagconnectors-j1979 camarodiagconnectors-j1979-legacy camarodiagconnectors-doip; do \
	    dest="$$dir/$$name"; test -L "$$dest" || ln -s "$(TARGET)" "$$dest"; \
	done

deb: $(TARGET)
	sh packaging/build-deb.sh "$(TARGET)"

# Optional native Qt 6 Widgets front end. Core CLI remains headless.
QT_CFLAGS = $(shell pkg-config --cflags Qt6Widgets)
QT_LIBS = $(shell pkg-config --libs Qt6Widgets)
DESKTOP_OBJECTS = build/j1979_desktop_commands.o build/j1979_desktop_process.o build/j1979_desktop_ui.o build/native_evidence_io.o build/j1979_can_network.o build/j1979_can.o build/j1979_isotp.o build/j1979_policy.o $(DECODER_OBJECTS)

build/j1979_desktop_ui.o: src/j1979_desktop_ui.cpp | build
	$(CXX) $(CPPFLAGS) $(VERSION_CPPFLAGS) $(INCLUDES) $(CXXFLAGS) $(CXXSTRICT) $(QT_CFLAGS) -fPIC -c $< -o $@

camarodiag-j1979-desktop: $(DESKTOP_OBJECTS)
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) $(QT_LIBS) -lutil -o $@

gui: camarodiag-j1979-desktop

install-gui: install gui
	install -m 0755 camarodiag-j1979-desktop "$(DESTDIR)$(PREFIX)/bin/camarodiag-j1979-desktop"
	install -d "$(DESTDIR)$(PREFIX)/share/applications"
	install -m 0644 packaging/camarodiag-j1979.desktop "$(DESTDIR)$(PREFIX)/share/applications/camarodiag-j1979.desktop"

deb-gui: $(TARGET) gui
	sh packaging/build-deb.sh "$(TARGET)" camarodiag-j1979-desktop

# Pure C++20 Mode 09 availability parser and exclusive evidence export.
test-j1979-mode09-data-review: build/test_j1979_mode09_data_review.o build/j1979_mode09_data_review.o build/j1979_mode09_physical_data.o build/j1979_mode09_physical.o build/j1979_mode09_data.o build/j1979_mode09_availability.o build/j1979_mode09_review.o build/native_json.o build/native_evidence_io.o build/j1979_vehicle_info.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-mode09-physical-data: build/test_j1979_mode09_physical_data.o build/j1979_mode09_physical_data.o build/j1979_mode09_physical.o build/j1979_mode09_data.o build/j1979_mode09_availability.o build/native_json.o build/native_evidence_io.o build/j1979_vehicle_info.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-mode09-data: build/test_j1979_mode09_data.o build/j1979_mode09_data.o build/native_evidence_io.o build/j1979_vehicle_info.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-mode09-availability: build/test_j1979_mode09_availability.o build/j1979_mode09_availability.o build/native_evidence_io.o
	$(CXX) $(CXXFLAGS) $(CXXSTRICT) $^ $(LDFLAGS) $(LDLIBS) -o $@

# Independent C++20 Mode 09 CAN report replay.
test-j1979-pid-availability: build/test_j1979_pid_availability.o build/j1979_pid_availability.o build/j1979_policy.o build/native_json.o build/native_evidence_io.o $(DECODER_OBJECTS)
	$(CXX) $(CXXFLAGS) $(CXXSTRICT) $^ $(LDFLAGS) $(LDLIBS) -o $@

test-j1979-mode09-review: build/test_j1979_mode09_review.o build/j1979_mode09_review.o build/j1979_mode09_physical.o build/j1979_mode09_availability.o build/native_evidence_io.o build/native_json.o
	$(CXX) $(CXXFLAGS) $(CXXSTRICT) $^ $(LDFLAGS) $(LDLIBS) -o $@

# Mode 09 physical state-machine test with an injected read-only ECU.
test-j1979-socketcan-bitrate: build/test_j1979_socketcan_bitrate.o build/j1979_socketcan_bitrate.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

test-j1979-mode06-review: build/test_j1979_mode06_review.o build/j1979_mode06_review.o build/j1979_mode06_physical.o build/j1979_monitor_scaling.o build/native_json.o build/native_evidence_io.o build/j1979_policy.o
	$(CXX) $(CXXFLAGS) $(CXXSTRICT) $^ $(LDFLAGS) $(LDLIBS) -o $@

test-j1979-mode06-physical: build/test_j1979_mode06_physical.o build/j1979_mode06_physical.o build/j1979_monitor_scaling.o build/native_json.o build/j1979_policy.o
	$(CXX) $(CXXFLAGS) $(CXXSTRICT) $^ $(LDFLAGS) $(LDLIBS) -o $@

test-j1979-mode09-physical: build/test_j1979_mode09_physical.o build/j1979_mode09_physical.o build/j1979_mode09_availability.o build/native_evidence_io.o
	$(CXX) $(CXXFLAGS) $(CXXSTRICT) $^ $(LDFLAGS) $(LDLIBS) -o $@

# Offline Android/Windows recovery evidence, without transport.
check-recovery-cli: $(TARGET) test-recovery-journal
	./test-recovery-journal ./$(TARGET)

test-recovery-journal: build/test_recovery_journal.o build/recovery_history.o build/recovery_report_inspection.o build/recovery_bundle.o build/doip_archive_scope.o build/recovery_journal.o build/native_json.o build/native_evidence_io.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) -o $@

# Native DoIP packet, UDS decoding and UDP network fixtures.
test-doip-wire: build/test_doip_wire.o build/doip_discovery_cli.o build/doip_archive_write.o build/doip_archive.o build/doip_archive_scope.o build/native_evidence_io.o build/doip_inventory.o build/doip_dtc.o build/doip_stream.o build/doip_session.o build/doip_wire.o build/doip_uds.o build/doip_discovery.o build/native_json.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) $(TLS_LIBS) $(ZIP_LIBS) -o $@

# Native Knowledge checks, using only existing OpenSSL and JSON code.
test-knowledge-native: build/test_knowledge_native.o build/knowledge_native.o build/knowledge_native_network.o build/knowledge_native_cache.o build/knowledge_native_search.o build/native_evidence_io.o build/native_json.o
	$(CXX) $(LDFLAGS) $^ $(LDLIBS) $(UPDATE_LIBS) $(KNOWLEDGE_LIBS) -o $@
