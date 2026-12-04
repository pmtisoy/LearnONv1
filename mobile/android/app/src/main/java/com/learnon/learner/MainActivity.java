package com.learnon.learner;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfRenderer;
import android.net.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class MainActivity extends Activity {
    private static final int INK=0xff182733, MUTED=0xff60717d, GREEN=0xff087f74, BG=0xfff5f7fa;
    private Repository repo;
    private LearnOnApp app;
    private LinearLayout content,root;
    private TextView notice;
    private boolean busy;
    private String screen="library";
    private long courseId,moduleId,quizId;
    private Bitmap pdfBitmap;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private TextView deadlineLabel;
    private LinearLayout answerControls;
    private Button submitButton;
    private long displayedDue;
    private boolean displayedLocked;
    private final Runnable deadlineTick=new Runnable(){public void run(){
        if(!"quiz".equals(screen)||deadlineLabel==null)return;
        long now=repo.now();boolean open=DeadlinePolicy.canEdit(now,displayedDue,displayedLocked);
        deadlineLabel.setText(now<0?"Reconnect to validate the time before answering.":now>=displayedDue?"Deadline passed. Answers remain saved; late submissions are rejected.":"Must reach server by "+date(displayedDue)+" · "+Math.max(0,(displayedDue-now)/60_000)+" min left");
        if(answerControls!=null)setChildrenEnabled(answerControls,open&&!busy);
        if(submitButton!=null)submitButton.setEnabled(open&&!busy);
        timer.postDelayed(this,1000);
    }};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);app=(LearnOnApp)getApplication();repo=app.repository;
        if(state!=null){screen=state.getString("screen","library");courseId=state.getLong("course");moduleId=state.getLong("module");quizId=state.getLong("quiz");}
        if(repo.account()==0)loginScreen();else render();
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
        if(repo.account()!=0&&online())task("Checking pending work…",()->{repo.sync();repo.refreshLibrary();},this::render);
    }
    @Override protected void onResume(){super.onResume();if(repo!=null&&repo.account()!=0&&online())SyncJob.schedule(this);}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("screen",screen);out.putLong("course",courseId);out.putLong("module",moduleId);out.putLong("quiz",quizId);}
    @Override protected void onDestroy(){timer.removeCallbacks(deadlineTick);super.onDestroy();}
    @Override public void onBackPressed(){back();}
    private void back(){if(busy)return;if(screen.equals("quiz")||screen.equals("lesson")){screen="course";render();}else if(!screen.equals("library")){screen="library";render();}else finish();}
    private void render(){
        try{
            if(repo.account()==0){loginScreen();return;}
            switch(screen){case "course"->courseScreen();case "lesson"->lessonScreen();case "quiz"->quizScreen();case "sync"->syncScreen();case "account"->accountScreen();default->libraryScreen();}
        }catch(Exception e){screen="library";libraryScreen();message(e.getMessage());}
    }
    private void frame(String eyebrow,String title){
        timer.removeCallbacks(deadlineTick);deadlineLabel=null;answerControls=null;submitButton=null;
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setPadding(dp(20),dp(12),dp(20),dp(8));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            int top,bottom;
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());top=bars.top;bottom=bars.bottom;}
            else {top=insets.getSystemWindowInsetTop();bottom=insets.getSystemWindowInsetBottom();}
            v.setPadding(dp(20),top+dp(12),dp(20),bottom+dp(8));return insets;
        });
        setContentView(root);root.requestApplyInsets();
        LinearLayout brand=new LinearLayout(this);brand.setGravity(Gravity.CENTER_VERTICAL);root.addView(brand);
        TextView logo=label("LearnOn",24,INK);logo.setTypeface(null,Typeface.BOLD);brand.addView(logo,new LinearLayout.LayoutParams(0,-2,1));
        TextView network=label(online()?"● Online":"● Offline",12,online()?GREEN:MUTED);brand.addView(network);
        notice=label("",13,MUTED);notice.setPadding(0,dp(8),0,dp(4));root.addView(notice);
        if(repo.account()!=0){int count=repo.queue().length();notice.setText(repo.needsLogin()?"Sign in again to sync · offline work retained":count>0?count+" activity item(s) need attention":"Saved activity is up to date");}
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(0,dp(20),0,dp(16));scroll.addView(content);
        TextView top=label(eyebrow.toUpperCase(java.util.Locale.ROOT),11,GREEN);top.setLetterSpacing(.12f);content.addView(top);
        TextView h=label(title,30,INK);h.setTypeface(null,Typeface.BOLD);h.setPadding(0,dp(7),0,dp(15));content.addView(h);
        if(repo.account()!=0){LinearLayout nav=new LinearLayout(this);root.addView(nav);nav.addView(nav("Courses","library"),new LinearLayout.LayoutParams(0,dp(52),1));nav.addView(nav("Sync","sync"),new LinearLayout.LayoutParams(0,dp(52),1));nav.addView(nav("Account","account"),new LinearLayout.LayoutParams(0,dp(52),1));}
    }
    private Button nav(String name,String target){Button b=button(name,false,()->{screen=target;render();});b.setTextSize(12);return b;}
    private void loginScreen(){
        screen="login";frame("Learner app","Learn wherever\nyou are.");
        paragraph("Sign in online to download your courses. Read lessons and prepare answers offline; quiz submissions must still reach the server before their deadline.");
        if(repo.account()!=0){paragraph("Your downloaded courses and pending work remain on this device. Reconnect with the same learner account.");addButton("Return to downloads",false,()->{screen="library";render();});}
        EditText email=input("Email address",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password=input("Password",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        JSONObject user=repo.user();if(user!=null){email.setText(user.optString("email"));email.setEnabled(false);}
        addButton("Sign in",true,()->{
            String e=email.getText().toString().trim(),p=password.getText().toString();
            if(e.isEmpty()||p.isEmpty()){message("Enter your email and password.");return;}
            password.setText("");task("Signing in…",()->{repo.login(e,p);repo.sync();repo.refreshLibrary();},()->{screen="library";render();});
        });
        paragraph("Use an existing LearnOn account in learner mode. First sign-in and downloads require internet.");
    }
    private void libraryScreen(){
        JSONObject user=repo.user();frame("Your learning space",user==null?"My courses":"Hello, "+user.optString("firstName","learner")+".");
        paragraph("Download a course while connected, then continue learning offline.");
        addButton("Refresh enrolled courses",true,()->task("Refreshing courses…",()->repo.refreshLibrary(),this::render));
        JSONArray list=repo.courses();
        if(list.length()==0)paragraph("No courses saved yet. Refresh while online. Enroll in courses on the website first.");
        for(int i=0;i<list.length();i++){
            JSONObject c=list.optJSONObject(i);if(c==null)continue;long id=c.optLong("id");JSONObject cached=repo.course(id);
            LinearLayout card=card(c.optString("title","Course"),c.optString("teacherName",""));
            if(cached!=null){JSONArray modules=cached.optJSONArray("modules");int completed=0;for(int j=0;j<modules.length();j++)if(modules.optJSONObject(j).optBoolean("completed"))completed++;
                card.addView(label("DOWNLOADED · "+completed+" / "+modules.length()+" lessons complete",12,GREEN));
                ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(Math.max(1,modules.length()));progress.setProgress(completed);card.addView(progress,new LinearLayout.LayoutParams(-1,dp(18)));
                card.addView(button("Continue learning",true,()->{courseId=id;screen="course";render();}));
            }else card.addView(button("Download course",true,()->download(id)));
        }
    }
    private void download(long id){task("Downloading course and PDFs…",()->repo.download(id),()->{courseId=id;screen="course";render();});}
    private void courseScreen()throws Exception{
        JSONObject snapshot=repo.course(courseId);if(snapshot==null){screen="library";render();return;}
        JSONObject info=snapshot.getJSONObject("info");frame("Downloaded course",info.optString("title"));paragraph(info.optString("description",""));
        paragraph("Downloaded "+snapshot.optString("downloadedAt")+". Text and PDF lessons work offline. External websites need internet.");
        if(info.optBoolean("archived"))paragraph("Archived course: available for reading; learning activity cannot be changed.");
        addButton("Update download",false,()->download(courseId));
        heading("Lessons");JSONArray modules=snapshot.getJSONArray("modules");
        for(int i=0;i<modules.length();i++){
            JSONObject m=modules.getJSONObject(i);long id=m.getLong("id");boolean completed=m.optBoolean("completed");
            LinearLayout card=card((i+1)+". "+m.optString("title"),m.optString("type")+" · "+(completed?"Complete on this device":"Not completed"));
            card.addView(button("Open lesson",false,()->{moduleId=id;screen="lesson";render();}));
        }
        heading("Quizzes");paragraph("Prepare each quiz online before going offline. Preparing reserves your one attempt. Submit early: saving locally does not meet the server deadline.");
        JSONArray quizzes=snapshot.getJSONArray("quizzes");if(quizzes.length()==0)paragraph("No quizzes in this course.");
        for(int i=0;i<quizzes.length();i++){
            JSONObject q=quizzes.getJSONObject(i);long id=q.getLong("id");JSONObject local=repo.quiz(id);
            LinearLayout card=card(q.optString("title"),"Due "+date(Instant.parse(q.getString("dueAt")).toEpochMilli()));
            if(local!=null){card.addView(label(quizStatus(local),13,GREEN));card.addView(button("Open quiz",true,()->{quizId=id;screen="quiz";render();}));}
            else card.addView(button("Prepare quiz offline",true,()->new AlertDialog.Builder(this).setTitle("Reserve your one attempt?")
                    .setMessage("Preparing downloads the questions and starts your one server attempt. You cannot restart it. It must reach the server before the deadline.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Prepare",(d,w)->task("Preparing quiz…",()->repo.prepareQuiz(courseId,id),()->{quizId=id;screen="quiz";render();})).show()));
        }
    }
    private JSONObject module()throws Exception{JSONArray modules=repo.course(courseId).getJSONArray("modules");for(int i=0;i<modules.length();i++)if(modules.getJSONObject(i).getLong("id")==moduleId)return modules.getJSONObject(i);throw new IllegalStateException("Lesson not found in this download.");}
    private void lessonScreen()throws Exception{
        JSONObject m=module();frame(m.optString("type")+" lesson",m.optString("title"));
        switch(m.optString("type")){
            case "TEXT"->paragraph(m.optString("content"));
            case "LINK"->{paragraph(m.optString("content"));paragraph("This external resource requires internet. Only its link is saved offline.");addButton("Open website",false,()->{
                try{Uri uri=Uri.parse(m.optString("content"));if(!"https".equals(uri.getScheme())&&!"http".equals(uri.getScheme()))throw new IllegalArgumentException();startActivity(new Intent(Intent.ACTION_VIEW,uri));}catch(Exception e){message("No supported browser is available.");}
            });}
            case "PDF"->pdf(m.getString("localPdf"),0);
        }
        boolean done=m.optBoolean("completed");addButton(done?"Lesson complete":"Mark lesson complete",true,()->{
            try{repo.complete(courseId,moduleId);render();if(online())task("Syncing progress…",()->repo.sync(),this::render);}catch(Exception e){message(e.getMessage());}
        });
        paragraph("Completion is saved on this device first. Check Sync for the server status.");
    }
    private void pdf(String path,int pageNumber){
        LinearLayout holder=new LinearLayout(this);holder.setOrientation(LinearLayout.VERTICAL);content.addView(holder);
        TextView caption=label("Loading PDF…",13,MUTED);holder.addView(caption);
        ImageView image=new ImageView(this);image.setAdjustViewBounds(true);image.setContentDescription("Downloaded PDF page");holder.addView(image,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout controls=new LinearLayout(this);holder.addView(controls);
        app.io.execute(()->{
            try(ParcelFileDescriptor descriptor=ParcelFileDescriptor.open(new File(path),ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer renderer=new PdfRenderer(descriptor)){
                int count=renderer.getPageCount();int number=Math.max(0,Math.min(pageNumber,count-1));Bitmap bitmap;
                try(PdfRenderer.Page page=renderer.openPage(number)){
                    float scale=Math.min(2f,1600f/Math.max(page.getWidth(),page.getHeight()));
                    bitmap=Bitmap.createBitmap(Math.max(1,(int)(page.getWidth()*scale)),Math.max(1,(int)(page.getHeight()*scale)),Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.WHITE);page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                }
                runOnUiThread(()->{
                    if(isFinishing()||!screen.equals("lesson")||!holder.isAttachedToWindow()){bitmap.recycle();return;}
                    pdfBitmap=bitmap;image.setImageBitmap(bitmap);caption.setText("Page "+(number+1)+" of "+count);
                    Button previous=button("Previous",false,()->{int index=content.indexOfChild(holder);content.removeView(holder);pdf(path,number-1);});previous.setEnabled(number>0);controls.addView(previous,new LinearLayout.LayoutParams(0,dp(52),1));
                    Button next=button("Next",false,()->{content.removeView(holder);pdf(path,number+1);});next.setEnabled(number+1<count);controls.addView(next,new LinearLayout.LayoutParams(0,dp(52),1));
                });
            }catch(Exception e){runOnUiThread(()->caption.setText("Could not open this PDF. Update the course download while online."));}
        });
    }
    private void quizScreen()throws Exception{
        JSONObject record=repo.quiz(quizId);if(record==null){screen="course";render();return;}
        JSONObject attempt=record.getJSONObject("attempt");frame("Offline-ready quiz",attempt.optString("title"));
        paragraph(quizStatus(record));
        if(!record.optString("rejection").isEmpty())paragraph(record.optString("rejection"));
        displayedDue=Instant.parse(attempt.getString("dueAt")).toEpochMilli();displayedLocked=record.optBoolean("locked")||attempt.optBoolean("graded")||attempt.optBoolean("submitted");
        deadlineLabel=label("",14,GREEN);content.addView(deadlineLabel);
        paragraph("Answers save automatically on this phone. Final submission locks them locally; it is accepted only when the server receives it on time.");
        if(attempt.optBoolean("graded"))heading("Score: "+attempt.optInt("score")+" / "+attempt.optInt("totalQuestions"));
        answerControls=new LinearLayout(this);answerControls.setOrientation(LinearLayout.VERTICAL);content.addView(answerControls);
        JSONArray questions=attempt.getJSONArray("questions");JSONObject answers=record.getJSONObject("answers");
        for(int i=0;i<questions.length();i++){
            JSONObject q=questions.getJSONObject(i);long qid=q.getLong("id");
            TextView prompt=label((i+1)+". "+q.getString("prompt"),18,INK);prompt.setPadding(0,dp(20),0,dp(8));answerControls.addView(prompt);
            RadioGroup group=new RadioGroup(this);answerControls.addView(group);JSONArray choices=q.getJSONArray("choices");
            for(int j=0;j<choices.length();j++){RadioButton radio=new RadioButton(this);radio.setId(j+1);radio.setText(choices.getString(j));radio.setTextSize(16);radio.setMinHeight(dp(52));radio.setTextColor(INK);group.addView(radio);}
            int selected=answers.optInt(""+qid,0);if(selected>0)group.check(selected);
            group.setOnCheckedChangeListener((g,choice)->{try{repo.answer(quizId,qid,choice);}catch(Exception e){message(e.getMessage());render();}});
            if(attempt.optBoolean("graded")&&!q.isNull("correctChoice"))answerControls.addView(label("Correct answer: "+choices.getString(q.getInt("correctChoice")-1),14,GREEN));
        }
        submitButton=button("Submit final answers",true,()->new AlertDialog.Builder(this).setTitle("Submit and lock your answers?")
                .setMessage(online()?"We will try to send them now. Server receipt before the deadline is required.":"You are offline. Answers will be queued, but will be rejected if they reach the server after the deadline.")
                .setNegativeButton("Keep editing",null).setPositiveButton("Lock and submit",(d,w)->{
                    try{repo.submit(quizId);render();if(online())task("Sending final answers…",()->repo.sync(),this::render);}catch(Exception e){message(e.getMessage());}
                }).show());content.addView(submitButton);
        addButton("Sync and refresh result",false,()->task("Checking server result…",()->{repo.sync();repo.refreshResult(quizId);},this::render));
        deadlineTick.run();
    }
    private String quizStatus(JSONObject record){
        JSONObject attempt=record.optJSONObject("attempt");
        if(!record.optString("rejection").isEmpty())return "Not accepted · local answers retained";
        if(attempt!=null&&attempt.optBoolean("graded"))return "Graded by server";
        if(record.optBoolean("synced"))return "Accepted by server · awaiting grading";
        if(record.optBoolean("locked"))return "Submitted on device · waiting to reach server";
        return "Prepared · answers saved on this device";
    }
    private void syncScreen(){
        frame("Activity queue","Keep your work\nconnected.");paragraph("Android retries queued activity when connected. Background work may be delayed by battery restrictions. For quizzes, open the app and sync well before the deadline.");
        addButton("Sync now",true,()->task("Syncing saved activity…",()->repo.sync(),this::render));
        if(repo.needsLogin())addButton("Sign in again",false,this::loginScreen);
        JSONArray queue=repo.queue();if(queue.length()==0)paragraph("No queued activity. Quiz drafts stay on your phone until you submit final answers.");
        for(int i=0;i<queue.length();i++){JSONObject op=queue.optJSONObject(i);LinearLayout card=card(("quiz".equals(op.optString("kind"))?"Quiz submission #":"Lesson completion #")+op.optLong("id"),op.optString("status"));if(!op.optString("error").isEmpty())card.addView(label(op.optString("error"),14,0xffa23535));}
    }
    private void accountScreen(){
        JSONObject user=repo.user();frame("Your account",user==null?"Learner":user.optString("firstName")+" "+user.optString("lastName"));
        paragraph(user==null?"":user.optString("email"));paragraph("Learner mode · LearnOn Android 0.1.0\n\nDownloads are private to this app and account. Your password is never saved. Uninstalling or clearing app data removes unsynced work.");
        addButton("Sign in again",false,this::loginScreen);
        addButton("Sign out",false,()->new AlertDialog.Builder(this).setTitle("Sign out of this device?").setMessage("Downloads and pending work stay isolated under this learner. They cannot sync until this same account signs in again.")
                .setNegativeButton("Stay signed in",null).setPositiveButton("Sign out",(d,w)->task("Signing out…",()->repo.logout(),this::loginScreen)).show());
    }
    @FunctionalInterface private interface Work{void run()throws Exception;}
    private void task(String title,Work work,Runnable done){
        if(busy)return;busy=true;if(notice!=null)notice.setText(title);setChildrenEnabled(content,false);
        app.io.execute(()->{String error=null;try{work.run();}catch(Exception e){error=e.getMessage()==null?"Could not connect. Your saved work is retained.":e.getMessage();}
            String message=error;runOnUiThread(()->{busy=false;if(isFinishing()||isDestroyed())return;done.run();if(message!=null)message(message);});});
    }
    private void addButton(String title,boolean primary,Runnable action){content.addView(button(title,primary,action));}
    private Button button(String title,boolean primary,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(15);b.setMinHeight(dp(50));b.setPadding(dp(12),dp(6),dp(12),dp(6));b.setTextColor(primary?Color.WHITE:GREEN);
        GradientDrawable bg=new GradientDrawable();bg.setColor(primary?GREEN:0xffe6f2ef);bg.setCornerRadius(dp(12));b.setBackground(bg);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(10),0,dp(3));b.setLayoutParams(lp);b.setOnClickListener(v->{if(!busy)action.run();});return b;
    }
    private LinearLayout card(String title,String detail){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(18),dp(18),dp(18),dp(18));
        GradientDrawable bg=new GradientDrawable();bg.setColor(Color.WHITE);bg.setCornerRadius(dp(18));bg.setStroke(dp(1),0xffe1e8ed);card.setBackground(bg);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(16),0,0);content.addView(card,lp);
        TextView h=label(title,20,INK);h.setTypeface(null,Typeface.BOLD);card.addView(h);
        if(detail!=null&&!detail.trim().isEmpty()){TextView d=label(detail,14,MUTED);d.setPadding(0,dp(7),0,dp(10));card.addView(d);}return card;
    }
    private EditText input(String hint,int type){EditText e=new EditText(this);e.setHint(hint);e.setInputType(type);e.setSingleLine(true);e.setTextSize(16);e.setMinHeight(dp(56));content.addView(e,new LinearLayout.LayoutParams(-1,dp(64)));return e;}
    private TextView label(String text,int size,int color){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(color);t.setLineSpacing(dp(3),1);return t;}
    private void paragraph(String text){TextView p=label(text,15,MUTED);p.setPadding(0,dp(4),0,dp(12));content.addView(p);}
    private void heading(String text){TextView h=label(text,23,INK);h.setTypeface(null,Typeface.BOLD);h.setPadding(0,dp(28),0,dp(6));content.addView(h);}
    private void message(String message){if(notice!=null){notice.setText(message);notice.setTextColor(0xffa23535);}Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private boolean online(){ConnectivityManager cm=getSystemService(ConnectivityManager.class);NetworkCapabilities cap=cm.getNetworkCapabilities(cm.getActiveNetwork());return cap!=null&&cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);}
    private String date(long millis){return DateTimeFormatter.ofPattern("MMM d, h:mm a z").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis));}
    private static void setChildrenEnabled(View v,boolean enabled){v.setEnabled(enabled);if(v instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)setChildrenEnabled(group.getChildAt(i),enabled);}
}
