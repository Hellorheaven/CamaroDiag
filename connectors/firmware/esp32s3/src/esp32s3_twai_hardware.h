#pragma once
#include "../../shared/j1979_can_read_exchange.h"
#include "j1979_usb_campaign.h"
#include <driver/gpio.h>
#include <driver/twai.h>

namespace cd {
// Board-specific TWAI lifecycle for the single-channel DIY MVP.
// GPIO numbers are injected by an explicitly reviewed board profile; this
// class deliberately contains no guessed DevKitC pin assignments.
// External hardware must pull TX_GATE_N high while the MCU is reset.
class Esp32S3TwaiHardware {
 public:
  struct Pins {
    gpio_num_t tx=GPIO_NUM_NC;
    gpio_num_t rx=GPIO_NUM_NC;
    gpio_num_t txGateN=GPIO_NUM_NC;
  };
  using Check=bool(*)(void* context);

  Esp32S3TwaiHardware(const Pins& pins,Check qualified,Check admitted,void* context)
    :pins_(pins),qualified_(qualified),admitted_(admitted),context_(context){}
  Esp32S3TwaiHardware(const Esp32S3TwaiHardware&)=delete;
  Esp32S3TwaiHardware& operator=(const Esp32S3TwaiHardware&)=delete;

  bool safeInitialize(){
    if(recovery_||installed_||!qualified_||!qualified_(context_)||!validPins())return fail();
    gpio_config_t gate{};
    gate.pin_bit_mask=uint64_t(1)<<pins_.txGateN;
    gate.mode=GPIO_MODE_OUTPUT;
    gate.pull_up_en=GPIO_PULLUP_DISABLE;
    gate.pull_down_en=GPIO_PULLDOWN_DISABLE;
    gate.intr_type=GPIO_INTR_DISABLE;
    if(gpio_config(&gate)!=ESP_OK||gpio_set_level(pins_.txGateN,1)!=ESP_OK)return fail();
    initialized_=gpio_get_level(pins_.txGateN)==1;
    return initialized_;
  }

  // Called only by the already-admitted local owner after durable intent.
  // TWAI starts with the external TX gate closed; the gate opens last.
  bool start(const J1979UsbCampaign::Profile& profile){
    if(!initialized_||recovery_||installed_||running_||!qualified_||!qualified_(context_)||
       !admitted_||!admitted_(context_)||!J1979CanReadSession::physicalPair(
          profile.tx,profile.rx,profile.extended)||profile.extended||profile.freeze||profile.live||
       profile.budgetMs<1||profile.budgetMs>600000u||!validPins())return false;
    if(gpio_set_level(pins_.txGateN,1)!=ESP_OK||gpio_get_level(pins_.txGateN)!=1)return fail();

    twai_general_config_t general=TWAI_GENERAL_CONFIG_DEFAULT(pins_.tx,pins_.rx,TWAI_MODE_NORMAL);
    general.tx_queue_len=1;
    general.rx_queue_len=8;
    general.alerts_enabled=TWAI_ALERT_TX_SUCCESS|TWAI_ALERT_TX_FAILED|
      TWAI_ALERT_BUS_OFF|TWAI_ALERT_RX_QUEUE_FULL|TWAI_ALERT_BUS_ERROR;
    const twai_timing_config_t timing=TWAI_TIMING_CONFIG_500KBITS();
    const twai_filter_config_t filter=TWAI_FILTER_CONFIG_ACCEPT_ALL();
    if(twai_driver_install(&general,&timing,&filter)!=ESP_OK)return fail();
    installed_=true;
    if(twai_start()!=ESP_OK)return stopAndVerify();
    twai_status_info_t status{};
    if(twai_get_status_info(&status)!=ESP_OK||status.state!=TWAI_STATE_RUNNING||
       !qualified_(context_)||!admitted_(context_)||gpio_get_level(pins_.txGateN)!=1)return stopAndVerify();
    if(gpio_set_level(pins_.txGateN,0)!=ESP_OK||gpio_get_level(pins_.txGateN)!=0)
      return stopAndVerify();
    running_=true;
    return qualified_(context_)&&admitted_(context_)&&running_?true:stopAndVerify();
  }

  // Close the physical TX path first, then stop and uninstall the controller.
  // Any uncertain result permanently latches recovery until a separate,
  // explicit service procedure verifies the hardware and clears the latch.
  bool stopAndVerify(){
    bool ok=true;
    if(pins_.txGateN==GPIO_NUM_NC||gpio_set_level(pins_.txGateN,1)!=ESP_OK||
       gpio_get_level(pins_.txGateN)!=1)ok=false;
    running_=false;
    if(installed_){
      twai_status_info_t before{};
      if(twai_get_status_info(&before)!=ESP_OK)ok=false;
      if(twai_stop()!=ESP_OK)ok=false;
      twai_status_info_t after{};
      if(twai_get_status_info(&after)!=ESP_OK||after.state!=TWAI_STATE_STOPPED||
         after.msgs_to_tx!=0)ok=false;
      if(twai_driver_uninstall()!=ESP_OK)ok=false;
      else installed_=false;
    }
    if(!ok){recovery_=true;return false;}
    return !installed_&&gpio_get_level(pins_.txGateN)==1;
  }

  void latchRecovery(){recovery_=true;(void)stopAndVerify();recovery_=true;}
  bool running()const{return running_&&!recovery_;}
  bool recoveryRequired()const{return recovery_;}
  bool txInhibited()const{
    return initialized_&&pins_.txGateN!=GPIO_NUM_NC&&gpio_get_level(pins_.txGateN)==1;
  }

 private:
  bool validPins()const{
    return pins_.tx!=GPIO_NUM_NC&&pins_.rx!=GPIO_NUM_NC&&pins_.txGateN!=GPIO_NUM_NC&&
      pins_.tx!=pins_.rx&&pins_.tx!=pins_.txGateN&&pins_.rx!=pins_.txGateN;
  }
  bool fail(){recovery_=true;(void)stopAndVerify();recovery_=true;return false;}
  Pins pins_;Check qualified_;Check admitted_;void* context_;
  bool initialized_=false,installed_=false,running_=false,recovery_=false;
};
}
