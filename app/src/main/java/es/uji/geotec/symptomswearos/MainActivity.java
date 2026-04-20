package es.uji.geotec.symptomswearos;

import android.app.Activity;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import es.uji.geotec.symptomswearos.command.CollectionCommand;
import es.uji.geotec.symptomswearos.command.RemoteCollectionCommand;
import es.uji.geotec.wearossensors.command.CommandClient;
import es.uji.geotec.wearossensors.permissions.PermissionsManager;
import es.uji.geotec.wearossensors.plainmessage.PlainMessageClient;
import es.uji.geotec.wearossensors.sensor.WearSensor; // Android Studio may flag this as unresolved, but it builds fine

public class MainActivity extends Activity {

    private LinearLayout linearLayout;
    private CollectionCommand command;
    private CommandClient commandClient;
    private PlainMessageClient messageClient;
    private ProgressBar progressBar;
    private String message;

    // needed to handle the edge case where the connection drops mid-exposure
    private boolean isCollecting = false;

    private enum UIState {
        COLLECTION,
        WAITING,
        PERMISSIONS_PENDING,
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        setupLayout();
        setupDestination();
        progressBar = findViewById(R.id.progress_bar);

        // don't rely on XML visibility defaults — the activity can be recreated
        // when the watch reconnects, and we want a predictable starting point
        switchUI(UIState.PERMISSIONS_PENDING);

        messageClient = new PlainMessageClient(this);
        messageClient.registerListener(message -> {
            this.message = message.getPlainMessage().getMessage().toString();
            Log.d("Received message", this.message);
            switch (this.message) {
                case "Permissions granted":
                    runOnUiThread(() -> {
                        // if the connection dropped while an exposure was running,
                        // clean that up instead of just flipping to WAITING —
                        // otherwise the sensor keeps running and the animation sticks
                        if (isCollecting) {
                            stopCollection();
                        } else {
                            switchUI(UIState.WAITING);
                        }
                    });
                    break;

                case "Permissions denied":
                    runOnUiThread(() -> switchUI(UIState.PERMISSIONS_PENDING));
                    break;

                case "Exposure started":
                    runOnUiThread(this::startCollection);
                    break;

                case "Exposure finished":
                    runOnUiThread(this::stopCollection);
                    break;
            }
        });

        PermissionsManager.setPermissionsActivity(this, RequestPermissionsActivity.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionsManager.launchRequiredPermissionsRequest(this);
        }
    }

    private void setupLayout() {
        linearLayout = findViewById(R.id.linear_layout);
        if (this.getResources().getConfiguration().isScreenRound()) {
            int padding = (int) (Resources.getSystem().getDisplayMetrics().widthPixels * 0.146467f);
            linearLayout.setPadding(padding, padding, padding, padding);
        }
    }

    public void setupDestination() {
        this.command = new RemoteCollectionCommand(this);
        // if you would rather collect on smartwatch:
        // this.command = new LocalCollectionCommand(this);
    }

    // call from UI thread only
    public void startCollection() {
        isCollecting = true;
        WearSensor heartRateSensor = WearSensor.HEART_RATE;
        this.command.executeStart(heartRateSensor);
        setupAnimation();
        switchUI(UIState.COLLECTION);
    }

    // call from UI thread only
    public void stopCollection() {
        isCollecting = false;
        WearSensor heartRateSensor = WearSensor.HEART_RATE;
        this.command.executeStop(heartRateSensor);

        // clear before hiding — if you do it the other way around the animation
        // can stay attached to the view and come back when it becomes visible again
        ImageView imageView = findViewById(R.id.heart_icon);
        imageView.clearAnimation();

        switchUI(UIState.WAITING);
    }

    // call from UI thread only
    public void setupAnimation() {
        Animation pulsating_animation = AnimationUtils.loadAnimation(this, R.anim.pulsating_animation);
        Animation blinking_animation = AnimationUtils.loadAnimation(this, R.anim.blinking_animation);
        AnimationSet animationSet = new AnimationSet(false);
        animationSet.addAnimation(pulsating_animation);
        animationSet.addAnimation(blinking_animation);
        ImageView imageView = findViewById(R.id.heart_icon);
        imageView.startAnimation(animationSet);
    }

    public void updateProgressBar(String message) {
        Log.d("AAAAA", "PROGRESS BAR RECEIVED");
        progressBar.setMax(100);
        try {
            int progress = Integer.parseInt(message);
            progressBar.setProgress(progress);
        } catch (NumberFormatException e) {
            Log.e("MainActivity", "Invalid progress value: " + message);
        }
    }

    // call from UI thread only
    public void switchUI(UIState state) {
        // always clear the animation when leaving COLLECTION, no matter how we got here
        if (state != UIState.COLLECTION) {
            ImageView imageView = findViewById(R.id.heart_icon);
            if (imageView != null) {
                imageView.clearAnimation();
            }
        }

        switch (state) {
            case PERMISSIONS_PENDING:
                findViewById(R.id.inform_permissions_pending).setVisibility(View.VISIBLE);
                findViewById(R.id.inform_start_exposure).setVisibility(View.GONE);
                findViewById(R.id.inform_data_collection).setVisibility(View.GONE);
                findViewById(R.id.heart_icon).setVisibility(View.GONE);
                // findViewById(R.id.progress_bar).setVisibility(View.GONE);
                break;
            case WAITING:
                findViewById(R.id.inform_permissions_pending).setVisibility(View.GONE);
                findViewById(R.id.inform_start_exposure).setVisibility(View.VISIBLE);
                findViewById(R.id.inform_data_collection).setVisibility(View.GONE);
                findViewById(R.id.heart_icon).setVisibility(View.GONE);
                // findViewById(R.id.progress_bar).setVisibility(View.GONE);
                break;
            case COLLECTION:
                findViewById(R.id.inform_permissions_pending).setVisibility(View.GONE);
                findViewById(R.id.inform_start_exposure).setVisibility(View.GONE);
                findViewById(R.id.inform_data_collection).setVisibility(View.VISIBLE);
                findViewById(R.id.heart_icon).setVisibility(View.VISIBLE);
                // findViewById(R.id.progress_bar).setVisibility(View.VISIBLE);
                break;
        }
    }
}