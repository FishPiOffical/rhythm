/*
 * Rhythm - A modern community (forum/BBS/SNS/blog) platform written in Java.
 * Modified version from Symphony, Thanks Symphony :)
 * Copyright (C) 2012-present, b3log.org
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.b3log.symphony.util;

/** 体验卡只改变 VIP1 月卡的价格和计时方式，权益始终来自该档位。 */
public enum ApiV3MembershipTrial {
    DAY(1, 128, "体验日卡"),
    WEEK(7, 896, "体验周卡");

    public static final String LEVEL_CODE = "VIP1_MONTH";
    public final int days;
    public final int price;
    public final String label;

    ApiV3MembershipTrial(final int days, final int price, final String label) {
        this.days = days;
        this.price = price;
        this.label = label;
    }
}
