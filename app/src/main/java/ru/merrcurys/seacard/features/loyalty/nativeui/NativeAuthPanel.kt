package ru.merrcurys.seacard.features.loyalty.nativeui

import ru.merrcurys.seacard.core.design.wallet.*

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.core.design.wallet.WalletGrid
import ru.merrcurys.seacard.domain.loyalty.LoyaltyAdapter
import ru.merrcurys.seacard.domain.loyalty.api.*

/** Only rendered if an approved native auth gateway is installed. No fake login form. */
@Composable
fun NativeAuthPanel(gateway:NativeAuthGateway,onConnected:(LoyaltyAdapter)->Unit){
    var phone by remember{mutableStateOf("")}
    var code by remember{mutableStateOf("")}
    var challenge by remember{mutableStateOf<OtpChallenge?>(null)}
    var error by remember{mutableStateOf<AuthError?>(null)}
    var busy by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val now by produceState(System.currentTimeMillis()){
        while(true){delay(1000);value=System.currentTimeMillis()}
    }
    fun request(){
        if(busy)return
        busy=true;error=null;code=""
        scope.launch{
            try{
                val result=NativePhoneAuth.begin(gateway,phone,System.currentTimeMillis())
                if(result.first!=null)challenge=result.first
                error=result.second
            }catch(c:kotlinx.coroutines.CancellationException){throw c}
            catch(_:Exception){error=AuthError.NETWORK}
            finally{busy=false}
        }
    }
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(WalletGrid.M)){
        val pending=challenge
        if(pending==null){
            Text("Войти в аккаунт",fontSize=24.sp,fontWeight=FontWeight.SemiBold)
            OutlinedTextField(phone,{phone=it.take(20)},label={Text("Номер телефона")},singleLine=true,
                enabled=!busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Phone),modifier=Modifier.fillMaxWidth())
            Button(onClick={request()},enabled=!busy&&NativePhoneAuth.normalize(phone)!=null,modifier=Modifier.fillMaxWidth().heightIn(min=WalletGrid.PrimaryAction)){
                Text("Получить SMS-код")
            }
        }else{
            Text("Введите SMS-код",fontSize=24.sp,fontWeight=FontWeight.SemiBold)
            Text("Отправлено на "+pending.maskedPhone)
            OutlinedTextField(code,{code=it.filter{c->c in '0'..'9'}.take(8)},singleLine=true,label={Text("Код")},
                enabled=!busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth())
            Button(onClick={
                if(busy)return@Button
                val value=code;code="";busy=true
                scope.launch{
                    try{
                        when(val result=pending.submit(gateway,value,System.currentTimeMillis())){
                            is AuthReply.Connected->{phone="";challenge=null;onConnected(result.adapter)}
                            is AuthReply.Failure->error=result.message
                        }
                    }catch(c:kotlinx.coroutines.CancellationException){throw c}
                    catch(_:Exception){error=AuthError.NETWORK}
                    finally{busy=false}
                }
            },enabled=!busy&&code.length in 4..8&&pending.available(now),modifier=Modifier.fillMaxWidth().heightIn(min=WalletGrid.PrimaryAction)){Text("Подтвердить")}
            TextButton(onClick={request()},enabled=!busy&&now>=pending.resendAtMillis){
                Text(if(now>=pending.resendAtMillis)"Отправить ещё раз" else "Повтор через ${((pending.resendAtMillis-now+999)/1000).coerceAtLeast(0)} с")
            }
            TextButton(onClick={challenge=null;code="";error=null},enabled=!busy){Text("Изменить номер")}
        }
        error?.let{
            Text(when(it){
                AuthError.INVALID_PHONE->"Проверьте номер телефона."
                AuthError.INVALID_CODE->"Проверьте SMS-код."
                AuthError.EXPIRED->"Срок действия кода истёк."
                AuthError.RATE_LIMITED->"Слишком много попыток. Подождите."
                AuthError.NOT_CONFIGURED->"Подключение пока недоступно."
                AuthError.NETWORK->"Не удалось связаться с сервисом."
            },color=MaterialTheme.colorScheme.error)
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}
