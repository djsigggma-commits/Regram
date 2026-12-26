"""Source guards for Back gesture compositing; frame output needs an Android device."""
from pathlib import Path

ACTION_BAR = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui/ActionBar"


def test_nav_bar_has_an_opaque_backdrop_below_the_moving_fragments():
    drawer = (ACTION_BAR / "DrawerLayoutContainer.java").read_text()
    dispatch = drawer.split("protected void dispatchDraw(@NonNull Canvas canvas)", 1)[1].split(
        "public boolean hasOverlappingRendering()", 1
    )[0]
    assert "final int bottomInset = systemAndCutoutInsets.bottom;" in dispatch  # not the IME
    assert "if (bottomInset > 0)" in dispatch
    assert "ColorUtils.compositeColors(" in dispatch
    assert "ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundGray), 255)" in dispatch
    assert dispatch.index("canvas.drawRect(0, Math.max(0, getHeight() - bottomInset)") < dispatch.index(
        "super.dispatchDraw(canvas)"
    )


def test_back_gesture_releases_the_outgoing_layer_before_reusing_it():
    layout = (ACTION_BAR / "ActionBarLayout.java").read_text()
    finish = layout.split("private void onSlideAnimationEnd(", 1)[1].split("private void prepareForMoving()", 1)[0]
    commit = finish.index("if (!backAnimation)")
    # Both commit and cancellation use the same cleanup, before the container swap.
    assert finish.index("resetPredictiveBackState();") < commit
    assert finish.index("containerView.setLayerType(LAYER_TYPE_NONE, null);") < commit
    assert finish.index("containerView.setAlpha(1f);") < commit
    reset = layout.split("private void resetPredictiveBackState()", 1)[1].split("public boolean onBackStarted(", 1)[0]
    assert "predictiveInput = false;" in reset
    assert "predictiveBackInProgress = false;" in reset
    assert "predictiveBackHasProgress = false;" in reset
