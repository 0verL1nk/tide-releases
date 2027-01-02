@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.tide.link

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.text.BasicTextField
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import org.json.*
import androidx.compose.foundation.text.KeyboardActions
import java.util.*

@Composable internal fun Main.Login(){
    val c=colours
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=16.dp),
        horizontalAlignment=Alignment.CenterHorizontally){
        Column(Modifier.widthIn(max=460.dp).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(16.dp)){
            val prefs=remember{getSharedPreferences("connection",android.content.Context.MODE_PRIVATE)}
            var saved by remember{mutableStateOf(prefs.getString("server","").orEmpty().takeIf{Session.valid(it)}?:"")}
            var url by remember{mutableStateOf(saved)}
            var editing by remember{mutableStateOf(false)}
            var email by remember{mutableStateOf("")}
            var code by remember{mutableStateOf("")}
            var sent by remember{mutableStateOf(false)}
            var wait by remember{mutableIntStateOf(0)}
            var error by remember{mutableStateOf("")}
            DisposableEffect(Unit){onDispose{loginEditing=false}}
            val base=url
            var confirming by remember{mutableStateOf(false)}
            SideEffect{loginEditing=editing||sent||email.isNotEmpty()||confirming}
            val valid=Session.valid(base)&&android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
            LaunchedEffect(wait){if(wait>0){kotlinx.coroutines.delay(1000);wait--}}
            fun go(verify:Boolean){
                if(authBusy)return
                authBusy=true;error=""
                val address=email.trim()
                val otp=code
                Thread{
                    val result=runCatching{
                        if(verify) Session.login(applicationContext,base,address,otp)
                        else Session.send(base,address)
                    }
                    runOnUiThread{
                        authBusy=false
                        if(isDestroyed)return@runOnUiThread
                        if(result.isFailure){
                            code=""
                            val fault=result.exceptionOrNull()
                            error=loginHint(verify,fault)
                            if(verify){
                                // A consumed OTP cannot be replayed after an ambiguous response.
                                sent=false
                            }else if(fault is java.io.IOException || (fault is HttpFailure && fault.status>=500)){
                                // Delivery may have succeeded after the proxy stopped waiting.
                                sent=true;wait=60
                            }
                        }else if(verify){
                            reset();host=base;hidden=maskPreference();load()
                        }else{sent=true;wait=60;code=""}
                    }
                }.start()
            }
            fun back(){
                if(authBusy)return
                error=""
                when{
                    editing->{editing=false;url=saved}
                    sent->{sent=false;code=""}
                    else->finish()
                }
            }
            BackHandler{back()}
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Action("back","返回",!authBusy){back()}
                Spacer(Modifier.weight(1f))
                if(!editing&&!sent){
                    TextButton({sheet="loginUpdate"},enabled=!authBusy){Text("应用更新")}
                    TextButton({editing=true;error=""},enabled=!authBusy){Text("高级选项")}
                }
            }
            val focus=remember{FocusRequester()}
            val manager=LocalFocusManager.current
            val mode=if(editing)0 else if(sent)2 else 1
            fun saveOrigin(){
                if(!Session.valid(base)||Session.origin(applicationContext).isNotEmpty())return
                if(!prefs.edit().putString("server",base).commit()){
                    error="无法保存服务地址";return
                }
                saved=base;editing=false;email="";code="";error=""
            }
            if(confirming)AlertDialog(onDismissRequest={confirming=false},
                title={Text("确认更改账本服务？")},
                text={Text("登录邮箱与验证码将发送至以下地址，请先核实服务归属。\n"+base)},
                confirmButton={TextButton({confirming=false;saveOrigin()}){Text("确认更改")}},
                dismissButton={TextButton({confirming=false}){Text("取消")}})
            fun submit(){
                if(authBusy||confirming)return
                when{
                    editing&&Session.valid(base)->{
                        manager.clearFocus()
                        if(base==saved||base==defaultOrigin||saved.isBlank())saveOrigin()
                        else confirming=true
                    }
                    !editing && saved.isBlank()->editing=true
                    sent && valid && code.length==6 ->go(true)
                    !sent && valid && wait==0 ->go(false)
                }
            }
            Spacer(Modifier.height(8.dp))
            Label(when(mode){0->"账本服务";2->"输入验证码";else->"邮箱登录"},29,bold=true)
            Hint(when{
                editing->"仅接受 HTTPS 域名，可附端口，不含路径和参数"
                sent->"若邮箱获准访问，请在 5 分钟内输入 6 位验证码"
                saved.isBlank()->"首次登录请先设置账本服务"
                saved==defaultOrigin->"验证邮箱后，只读查看你的账本"
                else->"只读访问 · "+saved
            })
            key(mode){
                val hint=when(mode){0->"https://";1->"邮箱";else->"验证码"}
                val value=when(mode){0->url;1->email;else->code}
                var focused by remember{mutableStateOf(false)}
                BasicTextField(value,{input->
                    error=""
                    when(mode){0->url=input;1->email=input.take(254);else->code=input.filter{it in '0'..'9'}.take(6)}
                },Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged{focused=it.isFocused}
                    .semantics{contentDescription=hint}.heightIn(min=56.dp),
                    enabled=!authBusy,singleLine=true,cursorBrush=SolidColor(c.accent),
                    textStyle=TextStyle(color=c.ink,fontSize=if(sent)28.sp else 19.sp,letterSpacing=if(sent)6.sp else 0.sp),
                    keyboardOptions=KeyboardOptions(keyboardType=when(mode){0->KeyboardType.Uri;1->KeyboardType.Email;else->KeyboardType.NumberPassword},
                        imeAction=ImeAction.Done),
                    keyboardActions=KeyboardActions(onDone={submit()}),
                    decorationBox={inner->Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterStart){
                        if(value.isEmpty())Label(hint,19,c.muted)
                        inner()
                    }})
                HorizontalDivider(color=if(focused)c.accent else c.control,thickness=if(focused)1.5.dp else .5.dp)
                if(sent)LaunchedEffect(Unit){focus.requestFocus()}
            }
            if(editing&&defaultOrigin.isNotEmpty()){
                Hint("默认服务 · "+defaultOrigin)
                TextButton({url=defaultOrigin;error="";manager.clearFocus()}){Text("恢复默认地址")}
            }
            if(editing&&base.isNotEmpty()&&!Session.valid(base))Label("请检查地址格式",14,c.warn)
            if(error.isNotEmpty())Label(error,14,c.warn)
            val enabled=when{editing->Session.valid(base);saved.isBlank()->true;sent->valid&&code.length==6;else->valid&&wait==0}
            Button({submit()},Modifier.fillMaxWidth().heightIn(min=50.dp),shape=RoundedCornerShape(10.dp),enabled=!authBusy&&enabled){
                if(authBusy)CircularProgressIndicator(Modifier.size(22.dp),color=LocalContentColor.current)
                else Text(when{editing->"保存地址";saved.isBlank()->"配置服务";sent->"登录并查看账本";wait>0->"$wait 秒后可重发";else->"获取验证码"})
            }
            if(sent)TextButton({go(false)},enabled=wait==0&&!authBusy){Text(if(wait>0)"$wait 秒后可重发" else "重新发送")}
        }
    }
}
