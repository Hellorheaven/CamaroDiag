#pragma once
#include <USBCDC.h>
#include <esp_event.h>
#include <freertos/FreeRTOS.h>
#include <freertos/portmacro.h>

namespace cd {
// Event-driven CDC session presence for the native ESP32-S3 USB device port.
// This is a transport-session generation, not proof of host identity: CU/1
// still requires the separate per-device HMAC credential and local approval.
class Esp32S3UsbCdcConnection {
 public:
  explicit Esp32S3UsbCdcConnection(USBCDC& cdc):cdc_(cdc){}
  Esp32S3UsbCdcConnection(const Esp32S3UsbCdcConnection&)=delete;
  Esp32S3UsbCdcConnection& operator=(const Esp32S3UsbCdcConnection&)=delete;

  bool begin(){
    if(active_&&active_!=this)return false;
    active_=this;
    portENTER_CRITICAL(&mux_);
    const bool alreadyRegistered=registered_;
    registered_=true;
    portEXIT_CRITICAL(&mux_);
    if(alreadyRegistered)return false;
    // Arduino-ESP32 registers its USBCDC object as the callback argument.
    cdc_.onEvent(ARDUINO_USB_CDC_ANY_EVENT,&eventThunk);
    if(static_cast<bool>(cdc_))markConnected();
    return true;
  }

  bool present()const{
    portENTER_CRITICAL(&mux_);
    const bool value=registered_&&connected_;
    portEXIT_CRITICAL(&mux_);
    return value;
  }

  uint64_t generation()const{
    portENTER_CRITICAL(&mux_);
    const uint64_t value=generation_;
    portEXIT_CRITICAL(&mux_);
    return value;
  }

 private:
  static void eventThunk(void* context,esp_event_base_t,int32_t eventId,void*){
    auto* cdc=static_cast<USBCDC*>(context);
    auto* self=active_;
    if(!self||cdc!=&self->cdc_)return;
    if(eventId==ARDUINO_USB_CDC_CONNECTED_EVENT)self->markConnected();
    else if(eventId==ARDUINO_USB_CDC_DISCONNECTED_EVENT)self->markDisconnected();
  }

  void markConnected(){
    portENTER_CRITICAL(&mux_);
    if(!connected_){
      ++generation_;
      if(!generation_)++generation_;
      connected_=true;
    }
    portEXIT_CRITICAL(&mux_);
  }

  void markDisconnected(){
    portENTER_CRITICAL(&mux_);
    connected_=false;
    portEXIT_CRITICAL(&mux_);
  }

  USBCDC& cdc_;
  mutable portMUX_TYPE mux_=portMUX_INITIALIZER_UNLOCKED;
  uint64_t generation_=0;
  bool connected_=false;
  bool registered_=false;
  // The Arduino USBCDC event API supplies its USBCDC object as callback
  // context, not a caller-provided context. This adapter is single-instance.
  inline static Esp32S3UsbCdcConnection* active_=nullptr;
};
}
