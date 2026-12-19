package dev.kats.smsbridge;

import android.Manifest;
import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.provider.*;
import android.telephony.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity {
    private TextView status, log, delivery;
    private LinearLayout routing, root, toolsPanel, diagnosticsPanel;
    private String page="home";
    private static final String CLIENT_URL="https://livesda3-rgb.github.io/sms-bridge/";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){ public void run(){ render(); handler.postDelayed(this,2000); }};
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density);}
    private TextView heading, summary, queue, back, note;
    private LinearLayout overview;
    private ScrollView scroll;
    private int ink, muted, surface, accent, tint, background;
    private String version;
    private final ServerUpdate updates=new ServerUpdate(this);

    private android.graphics.drawable.GradientDrawable shape(int color,int radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private TextView text(String s,int size){
        TextView v=new TextView(this);
        v.setText(s);v.setTextSize(size);v.setTextColor(size<16?muted:ink);
        v.setPadding(0,dp(5),0,dp(5));
        if(size>=19)v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return v;
    }
    private LinearLayout card(LinearLayout parent){
        LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(shape(surface,22));c.setPadding(dp(17),dp(12),dp(17),dp(14));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=dp(14);parent.addView(c,lp);return c;
    }
    private TextView action(String label,Runnable task){
        TextView v=text(label,16);v.setTextColor(accent);v.setMinHeight(dp(48));
        v.setGravity(android.view.Gravity.CENTER);v.setPadding(dp(9),dp(9),dp(9),dp(9));
        v.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x28007aff),shape(tint,15),null));
        v.setOnClickListener(x->task.run());v.setFocusable(true);return v;
    }
    private void button(LinearLayout box,String label,Runnable task){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(8);box.addView(action(label,task),lp);
    }
    private void toolbar(){
        background=isDark()?0xff101114:0xfff7f8fa; surface=isDark()?0xff1b1d22:0xffffffff;
        ink=isDark()?0xfff2f3f7:0xff17202c; muted=isDark()?0xffa7adb8:0xff596577;
        accent=isDark()?0xff69afff:0xff005fc9;tint=isDark()?0xff1a2c43:0xffeaf3ff;
        try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(PackageManager.NameNotFoundException ignored){version="";}
        scroll=new ScrollView(this);scroll.setBackgroundColor(background);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(root);setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,w)->{
            root.setPadding(dp(18)+w.getSystemWindowInsetLeft(),dp(12)+w.getSystemWindowInsetTop(),
                dp(18)+w.getSystemWindowInsetRight(),dp(24)+w.getSystemWindowInsetBottom());return w;
        });
        LinearLayout bar=new LinearLayout(this);bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        back=action("‹",()->showPage("home"));back.setTextSize(26);back.setContentDescription("Назад");
        bar.addView(back,dp(48),dp(48));
        TextView brand=text("SMS Bridge",19);brand.setGravity(android.view.Gravity.CENTER);
        bar.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView more=action("•••",this::menu);more.setContentDescription("Меню");
        bar.addView(more,dp(48),dp(48));root.addView(bar);
        heading=text("Сервер",32);heading.setPadding(0,dp(20),0,dp(16));root.addView(heading);
        overview=card(root);summary=text("",19);queue=text("",16);note=text("",14);
        overview.addView(summary);overview.addView(queue);overview.addView(note);
        overview.setOnClickListener(v->showPage("diagnostics"));
    }
    private void showPage(String target){
        page=target;
        boolean home=page.equals("home");
        heading.setText(home?"Сервер":page.equals("settings")?"Настройки":page.equals("sims")?"SIM и правила":"Диагностика");
        back.setVisibility(home?4:0);overview.setVisibility(home?0:8);
        toolsPanel.setVisibility(page.equals("settings")?0:8);
        diagnosticsPanel.setVisibility(page.equals("diagnostics")?0:8);
        routing.setVisibility(home||page.equals("sims")?0:8);
        renderRoutes();render();scroll.scrollTo(0,0);
    }
    @Override public void onBackPressed(){
        if(page.equals("home"))super.onBackPressed();else showPage("home");
    }

    @Override public void onCreate(Bundle state){
        setTheme(isDark()?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        toolbar();
        toolsPanel=card(root);
        toolsPanel.addView(text("Принимает SMS и отправляет их выбранному получателю через интернет. Для каждой SIM включите пересылку отдельно. MMS и отправка исходящих SMS не поддерживаются. После перезагрузки нужно один раз разблокировать телефон.",14));
        status=text("",14);toolsPanel.addView(status);
        button(toolsPanel,"1. Назначить основным SMS-приложением",()->{
            RoleManager rm=getSystemService(RoleManager.class);
            if(rm.isRoleAvailable(RoleManager.ROLE_SMS)) startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS),10);
        });
        button(toolsPanel,"2. Выдать разрешения",()->{
            ArrayList<String> permissions=new ArrayList<>(Arrays.asList(Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.READ_PHONE_STATE));
            if(Build.VERSION.SDK_INT>=33) permissions.add(Manifest.permission.POST_NOTIFICATIONS);
            permissions.removeIf(p->checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED);
            if(!permissions.isEmpty()) requestPermissions(permissions.toArray(new String[0]),11);
            else Toast.makeText(this,"Разрешения уже выданы",Toast.LENGTH_SHORT).show();
        });
        button(toolsPanel,"Настройки приложения / батареи",()->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName()))));
        button(toolsPanel,"Вернуть прежнее SMS-приложение",()->startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)));
        button(toolsPanel,"Проверить обновления",updates::check);
        routing=new LinearLayout(this);routing.setOrientation(LinearLayout.VERTICAL);root.addView(routing);
        diagnosticsPanel=card(root);
        delivery=text("",15);diagnosticsPanel.addView(delivery);
        diagnosticsPanel.addView(text("Принятие push-сервисом не подтверждает получение на телефоне. Последняя попытка может относиться к тесту.",14));
        log=text("",15);log.setTextIsSelectable(true);diagnosticsPanel.addView(log);
        showPage(state==null?"home":state.getString("page","home"));
        if(Intent.ACTION_SENDTO.equals(getIntent().getAction())) new AlertDialog.Builder(this).setTitle("Только приём SMS").setMessage("Отправка SMS в этой диагностической сборке не реализована. Верните прежнее SMS-приложение для отправки.").setPositiveButton("Понятно",null).show();
    }
    @Override protected void onResume(){super.onResume();handler.post(refresh);if(routing!=null)renderRoutes();try(BridgeStore b=new BridgeStore(this)){if(b.pending())DeliveryJob.schedule(this);}}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
    private void render(){
        boolean def=getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(this));
        StringBuilder s=new StringBuilder("Основное SMS-приложение: "+(def ? "ДА" : "НЕТ")+"\nAndroid "+Build.VERSION.RELEASE+"\n");
        for(String p:new String[]{Manifest.permission.RECEIVE_SMS,Manifest.permission.READ_SMS,Manifest.permission.READ_PHONE_STATE}) s.append(p.substring(p.lastIndexOf('.')+1)).append(": ").append(checkSelfPermission(p)==0 ? "да" : "нет").append("\n");
        if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==0){
            try {
                List<SubscriptionInfo> sims=getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();
                if(sims==null||sims.isEmpty()) s.append("Активные SIM не найдены\n");
                else for(SubscriptionInfo sim:sims) s.append("SIM ").append(sim.getSimSlotIndex()+1).append(" · ").append(sim.getDisplayName()).append(" · subId=").append(sim.getSubscriptionId()).append("\n");
            }catch(SecurityException e){s.append("Нет доступа к списку SIM\n");}
        }
        status.setText(s);
        try(BridgeStore b=new BridgeStore(this)){
            if(page.equals("home"))overview(b);
            if(page.equals("diagnostics"))delivery.setText(b.status());
        }
        if(page.equals("diagnostics"))try(Store db=new Store(this)){log.setText(db.display());}
        else log.setText("");
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("page",page);}

    private boolean isDark(){return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;}
    private void addConnection(){new AlertDialog.Builder(this).setTitle("Добавить подключение").setItems(new String[]{"Показать QR подключения","Сканировать ответный QR","Вставить данные вручную"},(x,n)->{if(n==0)invite();else if(n==1)scanRecipient();else importRecipient();}).show();return;}
    private void menu(){
        String[] items={"Сервер","Добавить подключение","Установить клиент · QR","SIM и правила","Диагностика","Настройки","О приложении","Проверить обновления"};
        new AlertDialog.Builder(this).setTitle("SMS Bridge").setItems(items,(d,i)->{
            if(i==1)addConnection();
            else if(i==2)installClient();
            else if(i==7)updates.check();
            else if(i==6)new AlertDialog.Builder(this).setTitle("SMS Bridge · "+version)
                .setMessage("Сервер для Android · Dmitrii Kats\n\nПриём и пересылка SMS. Исходящие SMS и MMS не поддерживаются. После перезагрузки разблокируйте телефон.")
                .setPositiveButton("Закрыть",null).show();
            else showPage(i==3?"sims":i==4?"diagnostics":i==5?"settings":"home");
        }).show();
    }
    private void connection(String[] recipient){new AlertDialog.Builder(this).setTitle(recipient[1]).setMessage("Статус: "+recipient[2]+"\nПодключение — это получатель. Назначение SIM настраивается отдельно.\nТестовый push проверяет интернет-доставку. Для полной проверки нужно новое SMS на SIM.").setPositiveButton("Тестовый push",(d,w)->{try(BridgeStore db=new BridgeStore(this)){db.test(recipient[0]);render();}catch(Exception e){fail(e);}}).setNeutralButton("Настроить SIM",(d,w)->{showPage("sims");}).setNegativeButton("Ещё",(d,w)->new AlertDialog.Builder(this).setTitle(recipient[1]).setItems(new String[]{"Диагностика","Отозвать доступ"},(x,n)->{if(n==0){showPage("diagnostics");}else new AlertDialog.Builder(this).setTitle("Отозвать доступ?").setMessage("Правила для этого получателя выключатся, его очередь будет удалена. Уже отправленные push отозвать нельзя.").setPositiveButton("Отозвать",(z,j)->{try(BridgeStore db=new BridgeStore(this)){db.revoke(recipient[0]);renderRoutes();}}).setNegativeButton("Отмена",null).show();}).show()).show();}
    private void installClient(){try{
        com.google.zxing.common.BitMatrix matrix=new com.google.zxing.qrcode.QRCodeWriter().encode(CLIENT_URL,com.google.zxing.BarcodeFormat.QR_CODE,640,640);
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(640,640,android.graphics.Bitmap.Config.RGB_565);for(int y=0;y<640;y++)for(int x=0;x<640;x++)bitmap.setPixel(x,y,matrix.get(x,y)?android.graphics.Color.BLACK:android.graphics.Color.WHITE);
        ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setAdjustViewBounds(true);
        new AlertDialog.Builder(this).setTitle("Установить клиент").setMessage("Этот QR открывает сайт, но не даёт доступ к SMS.\niPhone: Safari → Поделиться → На экран «Домой». Android: меню браузера → Установить приложение. Затем выполните отдельную привязку.").setView(image).setPositiveButton("Скопировать ссылку",(d,w)->((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("SMS Bridge",CLIENT_URL))).setNeutralButton("Поделиться",(d,w)->startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,CLIENT_URL),"Установить SMS Bridge"))).setNegativeButton("Закрыть",null).show();
    }catch(Exception e){fail(e);}}
    private void fail(Exception e){new AlertDialog.Builder(this).setTitle("Не удалось выполнить").setMessage(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()).setPositiveButton("Понятно",null).show();}
    private EditText input(String hint,String value){EditText e=new EditText(this);e.setHint(hint);e.setText(value);return e;}
    private void invite(){try(BridgeStore b=new BridgeStore(this)){
        JSONObject invitation=b.invite();String data=invitation.toString();
        com.google.zxing.common.BitMatrix matrix=new com.google.zxing.qrcode.QRCodeWriter().encode(data,com.google.zxing.BarcodeFormat.QR_CODE,800,800,Collections.singletonMap(com.google.zxing.EncodeHintType.CHARACTER_SET,"UTF-8"));
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(800,800,android.graphics.Bitmap.Config.RGB_565);
        for(int y=0;y<800;y++)for(int x=0;x<800;x++)bitmap.setPixel(x,y,matrix.get(x,y)?android.graphics.Color.BLACK:android.graphics.Color.WHITE);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(12),0,dp(12),0);
        ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setAdjustViewBounds(true);box.addView(image,new LinearLayout.LayoutParams(-1,-2));
        TextView countdown=text("",14);box.addView(countdown);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Сканируйте из SMS Bridge на iPhone").setMessage("На iPhone нажмите «Сканировать QR с Android», затем подключите уведомления. Ответный QR покажите камере этого телефона.").setView(box).setPositiveButton("Сканировать ответный QR",(d,w)->scanRecipient()).setNeutralButton("Скопировать текст",(d,w)->((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("SMS Bridge",data))).setNegativeButton("Закрыть",null).create();
        long expiry=invitation.getLong("expiresAt");
        Runnable timer=new Runnable(){public void run(){long seconds=Math.max(0,(expiry-System.currentTimeMillis())/1000);countdown.setText(seconds>0?"Осталось: "+seconds/60+":"+String.format(java.util.Locale.ROOT,"%02d",seconds%60):"Срок истёк. Закройте и создайте новый QR.");if(seconds==0)image.setVisibility(android.view.View.GONE);else if(dialog.isShowing())handler.postDelayed(this,1000);}};
        dialog.setOnDismissListener(d->handler.removeCallbacks(timer));dialog.show();timer.run();
    }catch(Exception e){fail(e);}}
    private void scanRecipient(){
        new com.google.zxing.integration.android.IntentIntegrator(this).setCaptureActivity(QrCaptureActivity.class).setDesiredBarcodeFormats(com.google.zxing.integration.android.IntentIntegrator.QR_CODE).setPrompt("Наведите камеру на ответный QR в SMS Bridge на iPhone").setBeepEnabled(false).setBarcodeImageEnabled(false).setOrientationLocked(false).initiateScan();
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        com.google.zxing.integration.android.IntentResult result=com.google.zxing.integration.android.IntentIntegrator.parseActivityResult(requestCode,resultCode,data);
        if(result!=null){if(result.getContents()!=null)confirmRecipient(result.getContents());return;}
        super.onActivityResult(requestCode,resultCode,data);
    }
    private void confirmRecipient(String raw){try(BridgeStore b=new BridgeStore(this)){
        JSONObject r=b.validateRecipient(raw);
        new AlertDialog.Builder(this).setTitle("Разрешить подключение?").setMessage("Получатель: "+r.getString("name")+"\nPush-сервис: "+WebPush.endpoint(r.getJSONObject("subscription").getString("endpoint")).getHost()+"\n\nПосле подтверждения выберите «Настроить SIM» и назначьте этого получателя.").setPositiveButton("Разрешить",(d,w)->{try(BridgeStore db=new BridgeStore(this)){db.approve(raw);showPage("sims");Toast.makeText(this,"Получатель добавлен. Настройте SIM и отправьте тестовый push.",Toast.LENGTH_LONG).show();}catch(Exception e){fail(e);}}).setNegativeButton("Отмена",null).show();
    }catch(Exception e){fail(e);}}
    private void importRecipient(){EditText v=input("Вставьте JSON получателя","");v.setMinLines(4);v.setMaxLines(10);
        new AlertDialog.Builder(this).setTitle("Добавить получателя вручную").setView(v).setPositiveButton("Проверить",(d,w)->confirmRecipient(v.getText().toString())).setNegativeButton("Отмена",null).show();
    }
    private boolean ready(){
        return getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(this))
            &&checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==0
            &&checkSelfPermission(Manifest.permission.RECEIVE_SMS)==0
            &&checkSelfPermission(Manifest.permission.READ_SMS)==0;
    }
    private void overview(BridgeStore db){
        long count=android.database.DatabaseUtils.queryNumEntries(db.getReadableDatabase(),"queue");
        android.net.ConnectivityManager cm=getSystemService(android.net.ConnectivityManager.class);
        android.net.NetworkCapabilities net=cm.getNetworkCapabilities(cm.getActiveNetwork());
        boolean online=net!=null&&net.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        boolean configured=ready()&&assigned;
        summary.setText(!ready()?"Нужны разрешения":!assigned?"Настройте пересылку":
            !online?"Нет интернета":count>0?"Ожидают отправки":"Пересылка настроена");
        summary.setTextColor(configured&&online?ink:isDark()?0xffffb866:0xff995000);
        queue.setText(count==0?"Очередь пуста":"В очереди: "+count);
        note.setText("Диагностика  ›");
        note.setTextColor(accent);
    }
    private boolean assigned;
    private void renderRoutes(){
        routing.removeAllViews();assigned=false;
        if(!page.equals("home")&&!page.equals("sims"))return;
        try(BridgeStore db=new BridgeStore(this)){
            List<String[]> people=db.recipients();
            Map<String,String> names=new HashMap<>();
            for(String[] p:people)if("активен".equals(p[2]))names.put(p[0],p[1]);
            List<SubscriptionInfo> sims=null;
            if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==0){
                try{sims=getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();}
                catch(SecurityException ignored){}
            }
            boolean home=page.equals("home");
            if(home&&(!ready()||names.isEmpty())){
                LinearLayout step=card(routing);
                if(!ready()){
                    step.addView(text("1. Разрешите приём SMS",19));
                    step.addView(text("Назначьте SMS Bridge основным приложением. Исходящие SMS и MMS не поддерживаются.",15));
                    button(step,"Открыть настройки",()->showPage("settings"));
                }else{
                    step.addView(text("2. Подключите телефон",19));
                    button(step,"Установить клиент по QR",this::installClient);
                    button(step,"Добавить подключение",this::addConnection);
                }
            }
            if(!home||ready()){
                if(sims==null||sims.isEmpty())routing.addView(text("Активные SIM недоступны",16));
                else{
                    LinearLayout box=card(routing);
                    box.addView(text("SIM-карты",19));
                    for(SubscriptionInfo sim:sims){
                        String key=SimIdentity.key(sim);String[] rule=db.route(key);
                        String title="SIM "+(sim.getSimSlotIndex()+1)+" · "+sim.getDisplayName();
                        String name=rule==null?null:names.get(rule[3]);
                        if(name!=null)assigned=true;
                        box.addView(text(rule==null?title:rule[1],17));
                        if(rule!=null&&!title.equals(rule[1]))box.addView(text(title,14));
                        button(box,name!=null?"→  "+name+"   ›":rule!=null&&rule[3]!=null?
                            "Проверить подключение":"Назначить получателя",()->editRoute(key,title));
                    }
                }
            }
            if(!home){
                for(String[] r:db.routes())button(routing,"Удалить профиль: "+r[1],()->new AlertDialog.Builder(this)
                    .setTitle("Удалить профиль и правило?").setMessage("Ожидающие сообщения этой SIM будут удалены из очереди.")
                    .setPositiveButton("Удалить",(d,w)->{try(BridgeStore b=new BridgeStore(this)){b.deleteRoute(r[0]);}renderRoutes();})
                    .setNegativeButton("Отмена",null).show());
                routing.addView(text("До 5 профилей. После замены SIM проверьте правила пересылки.",14));return;
            }
            if(!people.isEmpty()){
                LinearLayout box=card(routing);box.addView(text("Получатели",19));
                for(String[] p:people){
                    box.addView(text(p[1],17));box.addView(text(names.containsKey(p[0])?"Привязка активна":"Нужна новая привязка",14));
                    if(names.containsKey(p[0]))button(box,"Тестовый push",()->{
                        try(BridgeStore b=new BridgeStore(this)){b.test(p[0]);render();
                            Toast.makeText(this,"Тест добавлен в очередь",Toast.LENGTH_SHORT).show();}
                        catch(Exception e){fail(e);}
                    });
                    button(box,"Управление подключением",()->connection(p));
                }
            }
            if(!names.isEmpty())button(routing,"＋  Добавить подключение",this::addConnection);
        }catch(Exception e){fail(e);}
    }
    private void editRoute(String key,String title){try(BridgeStore b=new BridgeStore(this)){
        String[] old=b.route(key);List<String[]> recipients=b.recipients();LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),0,dp(20),0);
        EditText name=input("Имя SIM",old==null?title:old[1]),number=input("Номер SIM (вручную)",old==null?"":old[2]);name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});number.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});number.setInputType(android.text.InputType.TYPE_CLASS_PHONE);box.addView(name);box.addView(number);
        Spinner choices=new Spinner(this);List<String> labels=new ArrayList<>();labels.add("Пересылка выключена");int selected=0;for(String[] r:recipients){labels.add(r[1]+" · "+r[2]);if(old!=null&&r[0].equals(old[3]))selected=labels.size()-1;}choices.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));choices.setSelection(selected);box.addView(choices);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(title).setMessage("Сохранение правила очистит очередь этой SIM.").setView(box).setPositiveButton("Сохранить",null).setNegativeButton("Отмена",null).create();d.setOnShowListener(x->d.getButton(-1).setOnClickListener(y->{try(BridgeStore db=new BridgeStore(this)){String label=name.getText().toString().trim();if(label.isEmpty())throw new IllegalArgumentException("Укажите имя SIM");int i=choices.getSelectedItemPosition();db.route(key,label,number.getText().toString(),i==0?null:recipients.get(i-1)[0]);d.dismiss();renderRoutes();}catch(Exception e){fail(e);}}));d.show();
    }catch(Exception e){fail(e);}}

}
