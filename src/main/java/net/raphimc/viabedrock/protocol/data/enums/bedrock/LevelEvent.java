/*
 * This file is part of ViaBedrock - https://github.com/RaphiMC/ViaBedrock
 * Copyright (C) 2023-2027 RK_01/RaphiMC and contributors
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package net.raphimc.viabedrock.protocol.data.enums.bedrock;

import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectMap;
import com.viaversion.viaversion.libs.fastutil.ints.Int2ObjectOpenHashMap;

public enum LevelEvent {

    Undefined(0),
    SoundClick(1000),
    SoundClickFail(1001),
    SoundLaunch(1002),
    SoundOpenDoor(1003),
    SoundFizz(1004),
    SoundFuse(1005),
    SoundPlayRecording(1006),
    SoundGhastWarning(1007),
    SoundGhastFireball(1008),
    SoundBlazeFireball(1009),
    SoundZombieWoodenDoor(1010),
    SoundZombieDoorCrash(1012),
    SoundZombieInfected(1016),
    SoundZombieConverted(1017),
    SoundEndermanTeleport(1018),
    SoundAnvilBroken(1020),
    SoundAnvilUsed(1021),
    SoundAnvilLand(1022),
    SoundInfinityArrowPickup(1030),
    SoundTeleportEnderPearl(1032),
    SoundAddItem(1040),
    SoundItemFrameBreak(1041),
    SoundItemFramePlace(1042),
    SoundItemFrameRemoveItem(1043),
    SoundItemFrameRotateItem(1044),
    SoundExperienceOrbPickup(1051),
    SoundTotemUsed(1052),
    SoundArmorStandBreak(1060),
    SoundArmorStandHit(1061),
    SoundArmorStandLand(1062),
    SoundArmorStandPlace(1063),
    SoundPointedDripstoneLand(1064),
    SoundDyeUsed(1065),
    SoundInkSacUsed(1066),
    SoundAmethystResonate(1067),
    QueueCustomMusic(1900),
    PlayCustomMusic(1901),
    StopCustomMusic(1902),
    SetMusicVolume(1903),
    ParticlesShoot(2000),
    ParticlesDestroyBlock(2001),
    ParticlesPotionSplash(2002),
    ParticlesEyeOfEnderDeath(2003),
    ParticlesMobBlockSpawn(2004),
    ParticleCropGrowth(2005),
    ParticleSoundGuardianGhost(2006),
    ParticleDeathSmoke(2007),
    ParticleDenyBlock(2008),
    ParticleGenericSpawn(2009),
    ParticlesDragonEgg(2010),
    ParticlesCropEaten(2011),
    ParticlesCrit(2012),
    ParticlesTeleport(2013),
    ParticlesCrackBlock(2014),
    ParticlesBubble(2015),
    ParticlesEvaporate(2016),
    ParticlesDestroyArmorStand(2017),
    ParticlesBreakingEgg(2018),
    ParticleDestroyEgg(2019),
    ParticlesEvaporateWater(2020),
    ParticlesDestroyBlockNoSound(2021),
    ParticlesKnockbackRoar(2022),
    ParticlesTeleportTrail(2023),
    ParticlesPointCloud(2024),
    ParticlesExplosion(2025),
    ParticlesBlockExplosion(2026),
    ParticlesVibrationSignal(2027),
    ParticlesDripstoneDrip(2028),
    ParticlesFizzEffect(2029),
    WaxOn(2030),
    WaxOff(2031),
    Scrape(2032),
    ParticlesElectricSpark(2033),
    ParticleTurtleEgg(2034),
    ParticlesSculkShriek(2035),
    SculkCatalystBloom(2036),
    SculkCharge(2037),
    SculkChargePop(2038),
    SonicExplosion(2039),
    DustPlume(2040),
    StartRaining(3001),
    StartThunderstorm(3002),
    StopRaining(3003),
    StopThunderstorm(3004),
    GlobalPause(3005),
    SimTimeStep(3006),
    SimTimeScale(3007),
    ActivateBlock(3500),
    CauldronExplode(3501),
    CauldronDyeArmor(3502),
    CauldronCleanArmor(3503),
    CauldronFillPotion(3504),
    CauldronTakePotion(3505),
    CauldronFillWater(3506),
    CauldronTakeWater(3507),
    CauldronAddDye(3508),
    CauldronCleanBanner(3509),
    CauldronFlush(3510),
    AgentSpawnEffect(3511),
    CauldronFillLava(3512),
    CauldronTakeLava(3513),
    CauldronFillPowderSnow(3514),
    CauldronTakePowderSnow(3515),
    StartBlockCracking(3600),
    StopBlockCracking(3601),
    UpdateBlockCracking(3602),
    ParticlesCrackBlockDown(3603),
    ParticlesCrackBlockUp(3604),
    ParticlesCrackBlockNorth(3605),
    ParticlesCrackBlockSouth(3606),
    ParticlesCrackBlockWest(3607),
    ParticlesCrackBlockEast(3608),
    ParticlesShootWhiteSmoke(3609),
    ParticlesBreezeWindExplosion(3610),
    ParticlesTrialSpawnerDetection(3611),
    ParticlesTrialSpawnerSpawning(3612),
    ParticlesTrialSpawnerEjecting(3613),
    ParticlesWindExplosion(3614),
    ParticlesTrialSpawnerDetectionCharged(3615),
    ParticlesTrialSpawnerBecomeCharged(3616),
    AllPlayersSleeping(3617),
    SleepingPlayers(9801),
    JumpPrevented(9810),
    AnimationVaultActivate(9811),
    AnimationVaultDeactivate(9812),
    AnimationVaultEjectItem(9813),
    AnimationSpawnCobweb(9814),
    ParticleSmashAttackGroundDust(9815),
    ParticleLegacyEvent(0x4000),
    ParticleCreakingHeartTrail(9816);

    private static final Int2ObjectMap<LevelEvent> BY_VALUE = new Int2ObjectOpenHashMap<>();

    private final int value;

    static {
        for (LevelEvent value : values()) {
            if (!BY_VALUE.containsKey(value.value)) {
                BY_VALUE.put(value.value, value);
            }
        }
    }

    public static LevelEvent getByValue(final int value) {
        return BY_VALUE.get(value);
    }

    public static LevelEvent getByValue(final int value, final LevelEvent fallback) {
        return BY_VALUE.getOrDefault(value, fallback);
    }

    public static LevelEvent getByName(final String name) {
        for (LevelEvent value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return null;
    }

    public static LevelEvent getByName(final String name, final LevelEvent fallback) {
        for (LevelEvent value : values()) {
            if (value.name().equalsIgnoreCase(name)) {
                return value;
            }
        }
        return fallback;
    }

    LevelEvent(final LevelEvent value) {
        this(value.value);
    }

    LevelEvent(final int value) {
        this.value = value;
    }

    public int getValue() {
        return this.value;
    }

}
