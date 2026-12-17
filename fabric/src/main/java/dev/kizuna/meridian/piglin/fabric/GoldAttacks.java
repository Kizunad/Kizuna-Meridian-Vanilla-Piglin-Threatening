package dev.kizuna.meridian.piglin.fabric;

import dev.kizuna.meridian.piglin.server.PiglinGold;
import dev.kizuna.meridian.protocol.BodyProtobuf;
import dev.kizuna.meridian.technique.fabric.TechniqueFabric;
import dev.kizuna.meridian.technique.fabric.world.TechniqueExploitScope;
import dev.kizuna.meridian.technique.fabric.world.TechniqueTimingScope;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.Exploit;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.ExploitCondition;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.ExploitState;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.Timing;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.TimingKind;
import dev.kizuna.meridian.technique.server.TechniqueBinder;
import dev.kizuna.meridian.technique.server.TechniqueConditions;
import dev.kizuna.meridian.technique.server.TechniqueExploits;
import dev.kizuna.meridian.technique.server.TechniqueService;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.vanilla.fabric.IncomingDamage;
import dev.kizuna.meridian.vanilla.fabric.mixin.HurtCooldownAccess;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

final class GoldAttacks {
    static final double DART_RANGE = 12;
    static final double REACH = 2.5;
    private static final float DART_DAMAGE = 2;
    private static final float DART_QI_DAMAGE = 1;
    private static final int HOTBAR_AND_POCKET_SIZE = 18;
    private static final long MISS_RECOVERY_MILLIS = 1000;
    /** 金钱镖是截击：金粒赶在对方起手里打中，那一式断掉，再给一段硬直（基准毫秒，占位）。 */
    static final Timing DART_TIMING = Timing.newBuilder().setKind(TimingKind.INTERCEPT).setStaggerMillis(600).build();
    /** 吞宝的接续：对方手臂已伤（握不稳）才夺得下手里的金器；没伤只摸身上的金锭金粒。 */
    static final Exploit DEVOUR_EXPLOIT = Exploit.newBuilder()
            .addAny(ExploitCondition.newBuilder().setState(ExploitState.EXPLOIT_ARM_HURT)).build();
    private static final double UNSCALED = 1;
    private static final ResourceKey<DamageType> DART_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE,
            Identifier.parse("meridian_piglin:coin_dart"));
    private static final ResourceKey<DamageType> DART_QI_TYPE = ResourceKey.create(Registries.DAMAGE_TYPE,
            Identifier.parse("meridian_piglin:coin_dart_qi"));

    private GoldAttacks() {
    }

    static void register() {
        VanillaDamageFabric.registerDamageObserver(event -> {
            if (event.source() instanceof DartImpact impact) {
                impact.hitBody = true;
                if (!event.bodyDead() && event.input().guarded().isEmpty() && event.input().damageAfterEffects() > 0) {
                    event.input().hit().ifPresent(hit -> impact.part = hit.getPartId());
                }
            }
        });
    }

    static void dart(Mob caster, ServerLevel level) {
        // 收势那一刻甩出一粒金：视线上第一个活物吃这一下，金粒落在打中处或视线尽头。
        caster.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        var hit = ProjectileUtil.getHitResultOnViewVector(caster, entity -> entity instanceof LivingEntity, DART_RANGE);
        Vec3 origin = caster.getEyePosition();
        var nugget = new ItemEntity(level, origin.x, origin.y, origin.z, new ItemStack(Items.GOLD_NUGGET));
        nugget.setThrower(caster);
        if (hit instanceof EntityHitResult contact && contact.getEntity() instanceof LivingEntity target) {
            dartHit(level, caster, nugget, target);
        }
        nugget.setPos(hit.getLocation());
        nugget.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(nugget);
    }

    private static void dartHit(ServerLevel level, Mob caster, ItemEntity nugget, LivingEntity target) {
        // 扣血前先看对方在不在起手里；真打中了才截断、给硬直，被盾挡下的不算。
        var types = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE);
        var impact = new DartImpact(types.getOrThrow(DART_TYPE), nugget, caster);
        var judgement = TechniqueTimingScope.judge(target, DART_TIMING);
        if (!TechniqueTimingScope.during(target, impact, judgement, () -> target.hurtServer(level, impact, DART_DAMAGE))
                || !target.isAlive()) {
            return;
        }
        TechniqueTimingScope.settle(target, judgement, dartScale(caster));
        var qi = new IncomingDamage.QiSource(types.getOrThrow(DART_QI_TYPE), nugget, caster);
        if (impact.hitBody) {
            if (impact.part != null) {
                var extra = new VanillaDamageFabric.DirectDamage(target, qi, impact.part,
                        VanillaDamageFabric.bodyHp(DART_QI_DAMAGE));
                VanillaDamageFabric.damageDirect(extra);
            }
            return;
        }
        // 未绑定身体的目标沿用原版受击；附伤不改变主击留下的无敌帧门槛。
        var cooldown = (HurtCooldownAccess) target;
        float lastHit = cooldown.meridian$lastHurt();
        int invulnerability = target.invulnerableTime;
        try {
            target.hurtServer(level, qi, DART_QI_DAMAGE);
        } finally {
            cooldown.meridian$setLastHurt(lastHit);
            target.invulnerableTime = invulnerability;
        }
    }

    /** 伤害观察器只向本次主击返回实际命中部位。 */
    private static final class DartImpact extends DamageSource {
        private boolean hitBody;
        private String part;

        private DartImpact(Holder<DamageType> type, ItemEntity nugget, Mob caster) {
            super(type, nugget, caster);
        }
    }

    /** 金钱镖的身体加成：式已收势，按此刻的身体照起手的算法重算一次；绑不上槽按 1。 */
    static double dartScale(LivingEntity caster) {
        // 截击给的硬直按它缩放，和行矢、拳脚的截击同一套上下限。
        var definition = TechniqueFabric.service().registry().findLatest(GoldForms.PREFIX + "coin_dart");
        if (definition.isEmpty() || !definition.get().hasBodyScaling()) {
            return UNSCALED;
        }
        return VanillaDamageFabric.inspectBody(caster).map(BodyProtobuf::fromMessage).map(body -> {
            var bound = TechniqueBinder.bind(body, definition.get());
            if (!bound.hasBinding()) {
                return UNSCALED;
            }
            return TechniqueConditions.bodyScale(body, definition.get().getBodyScaling(),
                    bound.getBinding().getSlotsList());
        }).orElse(UNSCALED);
    }

    static void devour(Mob caster) {
        // 收势那一刻近身一抓：夺到金就完，落空了自己僵一下。
        caster.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        var hit = ProjectileUtil.getHitResultOnViewVector(caster, entity -> entity instanceof LivingEntity, REACH);
        if (hit instanceof EntityHitResult contact && contact.getEntity() instanceof LivingEntity target
                && takeGold(caster, target)) {
            return;
        }
        var recovery = new TechniqueService.Stagger(MISS_RECOVERY_MILLIS, 0, TechniqueService.StaggerKind.HOLD);
        TechniqueFabric.service().stagger(caster.getUUID(), recovery);
    }

    static boolean takeGold(LivingEntity caster, LivingEntity target) {
        // 手臂已伤，手里的金器先夺（一件，按一锭记）；没伤或手里没有，再摸副手、口袋里的金锭金粒，合计至多一锭。
        if (!(caster instanceof Piglin)) {
            return false;
        }
        long stored = PiglinGoldFabric.gold(caster);
        long free = PiglinGoldFabric.room(caster);
        List<Take> takes = new ArrayList<>();
        boolean wrested = holdsGoldTool(target) && TechniqueExploitScope.active(target, true, DEVOUR_EXPLOIT)
                .isPresent();
        for (ItemStack hand : List.of(target.getMainHandItem(), target.getOffhandItem())) {
            if (wrested && goldTool(hand)) {
                if (free < PiglinGold.INGOT_VALUE) {
                    return false;
                }
                takes.add(new Take(hand, 1, PiglinGold.INGOT_VALUE));
                return deposit(caster, stored, takes);
            }
        }
        long budget = Math.min(free, PiglinGold.INGOT_VALUE);
        budget -= collect(takes, target.getOffhandItem(), budget);
        if (target instanceof Player player) {
            var inventory = player.getInventory();
            for (int slot = 0; slot < HOTBAR_AND_POCKET_SIZE && budget > 0; slot++) {
                budget -= collect(takes, inventory.getItem(slot), budget);
            }
        } else {
            budget -= collect(takes, target.getMainHandItem(), budget);
            if (target instanceof Piglin piglin) {
                var inventory = piglin.getInventory();
                for (int slot = 0; slot < inventory.getContainerSize() && budget > 0; slot++) {
                    budget -= collect(takes, inventory.getItem(slot), budget);
                }
            }
        }
        return deposit(caster, stored, takes);
    }

    /** 此刻夺得下对方手里的金器：拿着金器，手臂又已伤。只看不出声，给出招前的挑式用。 */
    static boolean canWrest(LivingEntity target) {
        // 和真夺时同一条接续，但不报给接续的监听。
        return holdsGoldTool(target) && TechniqueExploits.holds(DEVOUR_EXPLOIT, TechniqueExploitScope.read(target));
    }

    static boolean holdsGoldTool(LivingEntity target) {
        return goldTool(target.getMainHandItem()) || goldTool(target.getOffhandItem());
    }

    private static boolean goldTool(ItemStack stack) {
        return stack.is(ItemTags.PIGLIN_LOVED) && stack.isDamageableItem();
    }

    private static long collect(List<Take> takes, ItemStack stack, long budget) {
        if (budget == 0 || !(stack.is(Items.GOLD_INGOT) || stack.is(Items.GOLD_NUGGET))) {
            return 0;
        }
        long unit = PiglinGold.NUGGET_VALUE;
        if (stack.is(Items.GOLD_INGOT)) {
            unit = PiglinGold.INGOT_VALUE;
        }
        int count = (int) Math.min(stack.getCount(), budget / unit);
        long value = count * unit;
        if (count > 0) {
            takes.add(new Take(stack, count, value));
        }
        return value;
    }

    private static boolean deposit(LivingEntity caster, long stored, List<Take> takes) {
        long value = takes.stream().mapToLong(Take::value).sum();
        if (value == 0 || PiglinGoldFabric.setGold(caster, stored + value).isEmpty()) {
            return false;
        }
        takes.forEach(take -> take.stack().shrink(take.count()));
        return true;
    }

    private record Take(ItemStack stack, int count, long value) { }
}
