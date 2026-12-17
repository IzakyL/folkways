package io.github.izakyl.folkways.core.shell.epicfight;

import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;

final class Playing {
    private Playing() {
    }

    static boolean matches(Animator animator, AssetAccessor<? extends StaticAnimation> expected) {
        var player = animator.getPlayerFor(expected);
        return player != null && !player.isEnd() && player.getRealAnimation().get() == expected.get();
    }
}
