package com.camarodiag.gen5.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.camarodiag.gen5.R
import com.camarodiag.gen5.data.obd.LfxFuelOperatingContext
import com.camarodiag.gen5.data.obd.Lfx2012FuelReadOnly
import com.camarodiag.gen5.ui.theme.*

@Composable
internal fun FlexFuelOperatingContextPanel(readings:List<Lfx2012FuelReadOnly.ContextReading>,current:Boolean){
    if(readings.isEmpty())return
    HorizontalDivider()
    Text(stringResource(R.string.flexfuel_context_title),fontWeight=FontWeight.Bold,color=CamaroAmber)
    if(!current)Text(stringResource(R.string.flexfuel_paired_not_current),color=CamaroAmber,fontSize=11.sp)
    readings.forEach{r->
        val title=fuelContextTitle(r.pid)
        val label=fuelContextValue(r)
        Text(stringResource(R.string.flexfuel_context_row,title,label),fontSize=12.sp,color=TextPrimary)
    }
    Text(stringResource(R.string.flexfuel_context_notice),fontSize=11.sp,color=TextMuted)
}
@Composable
private fun loopLabel(loop:LfxFuelOperatingContext.Loop?):String=stringResource(when(loop){
    LfxFuelOperatingContext.Loop.OPEN_WARMUP->R.string.flexfuel_context_open_warmup
    LfxFuelOperatingContext.Loop.CLOSED_FEEDBACK->R.string.flexfuel_context_closed
    LfxFuelOperatingContext.Loop.OPEN_LOAD_OR_DECELERATION->R.string.flexfuel_context_open_load
    LfxFuelOperatingContext.Loop.OPEN_SYSTEM_FAULT->R.string.flexfuel_context_open_fault
    LfxFuelOperatingContext.Loop.CLOSED_FEEDBACK_FAULT->R.string.flexfuel_context_closed_fault
    LfxFuelOperatingContext.Loop.RESERVED->R.string.flexfuel_context_reserved
    else->R.string.obd_not_available
})

@Composable
internal fun fuelContextTitle(pid:Int):String=stringResource(when(pid){
            LfxFuelOperatingContext.FUEL_SYSTEM->R.string.flexfuel_context_loop
            LfxFuelOperatingContext.LOAD->R.string.flexfuel_context_load
            LfxFuelOperatingContext.COOLANT->R.string.flexfuel_context_coolant
            else->R.string.flexfuel_context_rpm
        })

@Composable
internal fun fuelContextValue(r:Lfx2012FuelReadOnly.ContextReading?):String{
    if(r==null)return stringResource(R.string.obd_not_available)
    val value=r.value
    return when{
            r.availability==Lfx2012FuelReadOnly.Availability.UNSUPPORTED->stringResource(R.string.flexfuel_lfx2012_pid_unsupported)
            r.availability!=Lfx2012FuelReadOnly.Availability.REPORTED->stringResource(R.string.flexfuel_lfx2012_pid_no_response)
            r.pid==LfxFuelOperatingContext.FUEL_SYSTEM->stringResource(R.string.flexfuel_context_systems,
                loopLabel(r.fuelSystem1),loopLabel(r.fuelSystem2))
            value!=null->when(r.pid){
                LfxFuelOperatingContext.LOAD->stringResource(R.string.flexfuel_lfx2012_reported_percent,value)
                LfxFuelOperatingContext.COOLANT->stringResource(R.string.flexfuel_context_celsius,value)
                else->stringResource(R.string.flexfuel_context_rpm_value,value)
            }
            else->stringResource(R.string.obd_not_available)
        }
}
