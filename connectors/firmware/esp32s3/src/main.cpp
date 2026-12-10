#include <Arduino.h>

// The USB discovery protocol version is independent of the product release.
// Keep old host discovery compatible while embedding the actual built release.
#if __has_include("cd_release_version.generated.h")
#include "cd_release_version.generated.h"
#endif
#ifndef CD_RELEASE_VERSION
#define CD_RELEASE_VERSION "development"
#endif
static const char releaseIdentity[] = "CamaroDiag release " CD_RELEASE_VERSION;
static inline void retainReleaseIdentity() {
    // Read every byte through a volatile-qualified view. Merely passing the
    // address to empty inline assembly need not retain the array contents
    // under all optimization/link-time optimization configurations.
    const volatile char* bytes = releaseIdentity;
    for (size_t i = 0; i < sizeof(releaseIdentity); ++i) {
        (void)bytes[i];
    }
}

#if defined(CD_INTEGRITY_USB_UPDATE)
#include "firmware_update_native_runtime.h"
#include "firmware_integrity_usb_runtime.h"
#if defined(CD_UPDATE_ISOLATION_GPIO)
static cd::firmware_update::NativeUpdateUsb integrity_usb(
    static_cast<gpio_num_t>(CD_UPDATE_ISOLATION_GPIO));
static std::unique_ptr<cd::firmware_integrity::UsbRuntime> integrity_runtime;
void setup(){
    if(integrity_usb.begin())integrity_runtime.reset(
        new(std::nothrow) cd::firmware_integrity::UsbRuntime(integrity_usb,millis()));
    if(!integrity_runtime)integrity_usb.close();
}
void loop(){if(integrity_runtime)integrity_runtime->poll(millis());delay(1);}
#else
// Generic build: no invented wiring profile or implied physical qualification.
void setup(){}
void loop(){delay(100);}
#endif

#elif defined(CD_SECURE_USB_UPDATE)
#include "firmware_update_native_runtime.h"

// No guessed pin assignment. The board build must provide the dedicated
// independent hardware interlock. Missing profile stays inert.
#if defined(CD_UPDATE_ISOLATION_GPIO)
static cd::firmware_update::NativeUpdateRuntime updater(
    static_cast<gpio_num_t>(CD_UPDATE_ISOLATION_GPIO));
void setup(){(void)updater.begin(millis());}
void loop(){updater.poll(millis());delay(1);}
#else
void setup(){}
void loop(){delay(100);}
#endif

#elif defined(CD_BINARY_DISCOVERY)
#include "frame_receiver.h"
#include "discovery_session.h"
#include "firmware_integrity_bench_router.h"

static cd::firmware_integrity::BenchRouter maintenance;
static cd::FrameReceiver receiver;
static cd::DiscoverySession session;
static uint8_t reply[256]{};

void setup() { retainReleaseIdentity(); Serial.begin(115200); }

void loop() {
  using R=cd::FrameReceiver::Result;
  if (receiver.poll(millis()) == R::Fault) session.close();
  // Development build: after a protocol error, stop responding until reset.
  // No automatic downgrade, no physical commands.
  maintenance.poll(millis(),[](uint8_t b){
    if(session.closed())return;
    const auto result=receiver.feed(b,millis());
    if(result==R::Fault){session.close();return;}
    if(result==R::Ready){
      const auto* frame=receiver.frame();
      if(!frame){session.close();return;}
      const size_t length=session.dispatch(*frame,reply,sizeof(reply));
      if(!length||Serial.write(reply,length)!=length)session.close();
      if(!receiver.consume())session.close();
    }
  });
}
#else
#include "discovery_parser.h"
#include "firmware_integrity_bench_router.h"

static cd::firmware_integrity::BenchRouter maintenance;
static DiscoveryParser parser;

static void respond(DiscoveryParser::Result result) {
  using R = DiscoveryParser::Result;
  switch (result) {
    case R::Ping: Serial.println("PONG CamaroDiagConnectors 0.1.0"); break;
    case R::Caps: Serial.println("CAPS hs_can=disabled sw_can=disabled eeprom_read=disabled eeprom_write=disabled ecu_flash=disabled j2534=disabled"); break;
    case R::Status: Serial.println("STATUS mode=prototype write=disabled"); break;
    case R::Unsupported: Serial.println("ERR UNSUPPORTED"); break;
    case R::Malformed: Serial.println("ERR MALFORMED"); break;
    case R::TooLong: Serial.println("ERR LINE_TOO_LONG"); break;
    case R::Timeout: Serial.println("ERR TIMEOUT"); break;
    case R::None: break;
  }
}

void setup() { retainReleaseIdentity(); Serial.begin(115200); }

void loop() {
  parser.expire(millis());
  // Limit each iteration so sustained USB traffic cannot monopolize the loop.
  maintenance.poll(millis(),[](uint8_t byte){respond(parser.feed(byte,millis()));});
}

#endif
