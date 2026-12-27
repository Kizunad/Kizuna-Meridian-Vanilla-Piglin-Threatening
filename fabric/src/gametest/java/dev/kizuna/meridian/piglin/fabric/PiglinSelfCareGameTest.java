package dev.kizuna.meridian.piglin.fabric;

import static dev.kizuna.meridian.piglin.fabric.PiglinTestBodies.spawn;

import dev.kizuna.meridian.inventory.MobInventories;
import dev.kizuna.meridian.medical.MedicalCare;
import dev.kizuna.meridian.medical.SelfCare;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 猪灵脱战以后用自己包里的绷带治伤，包里没有就不治。 */
public final class PiglinSelfCareGameTest {
    private static final int MAX_TICKS = 700;
    private static final int DONE_BY = 550;
    /** 胸口四十，掉这么多就值得包一卷。 */
    private static final double WOUND = 12;

    @GameTest(maxTicks = MAX_TICKS)
    public void woundedPiglinBandagesFromItsOwnPack(GameTestHelper test) {
        bandages(test, EntityTypes.PIGLIN);
    }

    @GameTest(maxTicks = MAX_TICKS)
    public void woundedBruteBandagesFromItsOwnPack(GameTestHelper test) {
        bandages(test, EntityTypes.PIGLIN_BRUTE);
    }

    @GameTest(maxTicks = MAX_TICKS)
    public void piglinWithAnEmptyPackDoesNothing(GameTestHelper test) {
        Mob piglin = wounded(test, EntityTypes.PIGLIN);
        test.onEachTick(() -> test.assertFalse(SelfCare.treating(piglin), "包里没药还治上了"));
        test.runAfterDelay(DONE_BY, () -> {
            test.assertTrue(piglin.isAlive() && MedicalCare.stateOf(piglin).isEmpty(), "人没了，或者凭空包上了");
            test.succeed();
        });
    }

    private static void bandages(GameTestHelper test, EntityType<? extends LivingEntity> type) {
        Mob piglin = wounded(test, type);
        MobInventories.inventory(piglin).insert(new ItemStack(bandage(), 2));
        test.assertTrue(count(piglin) == 2, "绷带没放进包：" + count(piglin));
        test.succeedWhen(() -> {
            test.assertTrue(count(piglin) == 1, "应当用掉一卷：" + count(piglin));
            test.assertFalse(MedicalCare.stateOf(piglin).isEmpty(), "用掉了却没包上");
        });
    }

    private static Mob wounded(GameTestHelper test, EntityType<? extends LivingEntity> type) {
        var piglin = (AbstractPiglin) spawn(test, type);
        // 主世界里十五秒就变僵尸，治不完。
        piglin.setImmuneToZombification(true);
        piglin.setPersistenceRequired();
        PiglinTestBodies.vanillaDamage(piglin, "chest", WOUND);
        return piglin;
    }

    private static Item bandage() {
        return BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("meridian_medical", "bandage"));
    }

    private static int count(Mob mob) {
        return MobInventories.inventory(mob).snapshot().stream().filter(stack -> stack.is(bandage()))
                .mapToInt(ItemStack::getCount).sum();
    }
}
