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
package org.b3log.symphony.model;

import org.b3log.symphony.util.ApiV3Exception;
import org.b3log.symphony.util.ApiV3WriteInputs;

/** 固定报价与期限由服务端决定。调整价格、期限或权益时必须增加对应商品的报价版本。 */
public enum LimitedAppearance {
    NIGHT_VOYAGE("night-voyage", "夜航", 10_000, 90, 1),
    AQUARIUM("aquarium", "海底藏馆", 20_000, 90, 1),
    MOONRISE("moonrise", "月下鲸跃", 50_000, 0, 1),
    LIGHTHOUSE("lighthouse", "灯塔互助专场", 100_000, 7, 1);

    // 永久权益在库内可与限时权益一起按 expiresAt 过滤，对外以 days=0、expiresAt=0 表示。
    private static final long PERMANENT = 8_640_000_000_000_000L;
    public final String id;
    public final String title;
    public final int price;
    public final int days;
    public final int revision;

    LimitedAppearance(String id, String title, int price, int days, int revision) {
        this.id = id;
        this.title = title;
        this.price = price;
        this.days = days;
        this.revision = revision;
    }

    public static LimitedAppearance product(final Object id) {
        for (final var item : values()) {
            if (item.id.equals(id)) return item;
        }
        throw ApiV3WriteInputs.invalid();
    }

    public String rowId(final String actor) {
        return this == LIGHTHOUSE ? id : actor + ":" + id;
    }

    public long expiry(final long now, final Long previous) {
        if (this == MOONRISE) {
            if (previous != null) throw new ApiV3Exception(409, "already_owned", "已有永久纪念章");
            return PERMANENT;
        }
        if (this == LIGHTHOUSE && previous != null && previous > now) {
            throw new ApiV3Exception(409, "lighthouse_occupied", "本期灯塔已有赞助人");
        }
        final long expiresAt = Math.addExact(previous == null ? now : Math.max(previous, now), days * 86_400_000L);
        if (expiresAt >= PERMANENT) throw ApiV3WriteInputs.invalid();
        return expiresAt;
    }

    public long displayExpiry(final long expiresAt) {
        return this == MOONRISE ? 0 : expiresAt;
    }

    public String description(final boolean renewal) {
        return switch (this) {
            case MOONRISE -> "购买纪念章：" + title + "（永久）";
            case LIGHTHOUSE -> "赞助" + title + "（" + days + "天）";
            default -> (renewal ? "续期外观：" : "购买外观：") + title + "（" + days + "天）";
        };
    }
}
