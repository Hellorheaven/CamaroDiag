#pragma once
#include "esp32s3_twai_hardware.h"

namespace cd {
// GPIO allocation for the BOM-selected ESP32-S3-DevKitC-1 N16R8.
// GPIO4/5/6 are exposed on the DevKitC-1 J1 header; native USB D-/D+
// remain on GPIO19/20. Re-check the silkscreen and board revision on receipt.
struct Esp32S3DevKitC1N16R8Profile {
  static constexpr gpio_num_t TwaiTx=GPIO_NUM_4;
  static constexpr gpio_num_t TwaiRx=GPIO_NUM_5;
  static constexpr gpio_num_t TxGateN=GPIO_NUM_6;

  static Esp32S3TwaiHardware::Pins pins(){
    Esp32S3TwaiHardware::Pins value;
    value.tx=TwaiTx;
    value.rx=TwaiRx;
    value.txGateN=TxGateN;
    return value;
  }
};
}
