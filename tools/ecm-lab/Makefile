# Standalone lab, never included in the product or its installer.
CXX ?= c++
CXXFLAGS ?= -O2 -g
.PHONY: all self-test clean
# The guard source is reused, not duplicated. It is Linux-only.
ifeq ($(shell uname -s),Linux)
VCAN_SOURCE = ../obd-simulator/linux/vcan_guard.cpp
VCAN_HEADER = ../obd-simulator/linux/vcan_guard.hpp
endif
all: synthetic-ecu
synthetic-ecu: synthetic_ecu.cpp synthetic_ecu.hpp $(VCAN_SOURCE) $(VCAN_HEADER)
	$(CXX) $(CXXFLAGS) -std=c++20 -Wall -Wextra -Wpedantic synthetic_ecu.cpp $(VCAN_SOURCE) -o $@
self-test: synthetic-ecu
	./synthetic-ecu --self-test
clean:
	rm -f synthetic-ecu
