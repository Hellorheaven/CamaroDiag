# Standalone lab, never included in the product or its installer.
CXX ?= c++
CXXFLAGS ?= -O2 -g
.PHONY: all self-test clean
all: synthetic-ecu
synthetic-ecu: synthetic_ecu.cpp synthetic_ecu.hpp
	$(CXX) $(CXXFLAGS) -std=c++20 -Wall -Wextra -Wpedantic $< -o $@
self-test: synthetic-ecu
	./synthetic-ecu --self-test
clean:
	rm -f synthetic-ecu
