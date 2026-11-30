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
var FishPiChatPortrait = (function(exports) {
	Object.defineProperty(exports, Symbol.toStringTag, { value: "Module" });
	//#region src/components/cultivation/faceColors.ts
	const hairColors = {
		knot: {
			line: "#262838",
			dark: "#303448",
			mid: "#414960",
			light: "#66788b",
			glint: "#a9b5ba"
		},
		short: {
			line: "#31303a",
			dark: "#3d3945",
			mid: "#564d5b",
			light: "#81727a",
			glint: "#b39c92"
		},
		silver: {
			line: "#596276",
			dark: "#8294a4",
			mid: "#bfced2",
			light: "#e7eeea",
			glint: "#ffffef"
		},
		twin: {
			line: "#3c2e3b",
			dark: "#493643",
			mid: "#624351",
			light: "#8f6970",
			glint: "#c49b91"
		},
		braid: {
			line: "#27353d",
			dark: "#33404b",
			mid: "#455767",
			light: "#748993",
			glint: "#acbec0"
		},
		pony: {
			line: "#34293b",
			dark: "#413449",
			mid: "#5a4660",
			light: "#896d86",
			glint: "#b49bad"
		},
		wave: {
			line: "#4b3437",
			dark: "#5c4140",
			mid: "#795952",
			light: "#aa8272",
			glint: "#cfb094"
		}
	};
	const irises = {
		calm: [
			"#493b37",
			"#77553f",
			"#bf9861"
		],
		keen: [
			"#353b3b",
			"#465b59",
			"#8aab91"
		],
		apricot: [
			"#59403b",
			"#925b39",
			"#d5a05f"
		],
		smile: [
			"#59403c",
			"#8c5e4d",
			"#c88e70"
		],
		peach: [
			"#4b373f",
			"#815262",
			"#c48889"
		]
	};
	function mix$1(color, toward, amount) {
		const channel = (offset) => {
			const a = parseInt(color.slice(offset, offset + 2), 16);
			const b = parseInt(toward.slice(offset, offset + 2), 16);
			return Math.round(a + (b - a) * amount).toString(16).padStart(2, "0");
		};
		return "#" + channel(1) + channel(3) + channel(5);
	}
	function hairPaint(hair, color) {
		if (!color) return hairColors[hair];
		const pigment = color.toLowerCase();
		const original = Object.values(hairColors).find((p) => p.mid === pigment);
		if (original) return original;
		const mid = mix$1(pigment, "#938d94", .12);
		return {
			line: mix$1(mid, "#080910", .6),
			dark: mix$1(mid, "#101222", .32),
			mid,
			light: mix$1(mid, "#f7e9df", .22),
			glint: mix$1(mid, "#fff6e4", .56)
		};
	}
	function irisPaint(eyes, color) {
		if (!color) return irises[eyes];
		const pigment = color.toLowerCase();
		const original = Object.values(irises).find((p) => p[1] === pigment);
		if (original) return original;
		const mid = mix$1(pigment, "#967b79", .08);
		return [
			mix$1(mid, "#241e2b", .53),
			mid,
			mix$1(mid, "#fff3dc", .43)
		];
	}
	//#endregion
	//#region src/components/cultivation/illustratedHead.ts
	const illustratedSkinTones = {
		wheat: {
			light: "#ffdec0",
			base: "#efb78f",
			shadow: "#cb9276",
			line: "#9a685e",
			blush: "#d87f72"
		},
		fair: {
			light: "#fff0d8",
			base: "#ffe2cb",
			shadow: "#eab59e",
			line: "#b98275",
			blush: "#e99891"
		},
		umber: {
			light: "#d19872",
			base: "#ae7257",
			shadow: "#885042",
			line: "#68433d",
			blush: "#bb665f"
		},
		honey: {
			light: "#f3c38a",
			base: "#d99e64",
			shadow: "#bd825a",
			line: "#905f4b",
			blush: "#c77c65"
		},
		rose: {
			light: "#ffe0cf",
			base: "#f5c0b3",
			shadow: "#d59a94",
			line: "#a77473",
			blush: "#df8990"
		}
	};
	const paths$1 = new Map();
	function shape$1(c, d, fill, stroke, width = 1.65) {
		let path = paths$1.get(d);
		if (!path) {
			path = new Path2D(d);
			paths$1.set(d, path);
		}
		if (fill) {
			c.fillStyle = fill;
			c.fill(path);
		}
		if (stroke) {
			c.strokeStyle = stroke;
			c.lineWidth = width;
			c.stroke(path);
		}
	}
	function wash$1(c, x1, y1, x2, y2, ...colors) {
		const g = c.createLinearGradient(x1, y1, x2, y2);
		colors.forEach((color, i) => g.addColorStop(i / (colors.length - 1), color));
		return g;
	}
	function oval$1(c, x, y, rx, ry, color, tilt = 0) {
		c.beginPath();
		c.ellipse(x, y, rx, ry, tilt, 0, 2 * Math.PI);
		c.fillStyle = color;
		c.fill();
	}
	function pin(c, x, y, metal = "#e6c780") {
		c.save();
		c.translate(x, y);
		shape$1(c, "M-10 4L14 -6", void 0, "#6a5251", 2.6);
		shape$1(c, "M-9 3L14 -7", void 0, metal, 1.45);
		shape$1(c, "M14 -7Q15 -12 19 -12Q22 -9 18 -6Q16 -5 14 -7Z", "#89bfb0", "#516e69", .85);
		oval$1(c, 18, -10, 1.5, .75, "#e2edce", -.4);
		c.restore();
	}
	function braid(c, x, y, p) {
		c.save();
		c.translate(x, y);
		c.rotate(-.13);
		for (let i = 0; i < 6; i++) {
			c.save();
			c.translate(i * 1.15, 10 * i);
			const taper = 1 - i * .07;
			c.scale(taper, taper);
			shape$1(c, "M-3 -3C-15 0 -10 11 0 16C11 12 12 3 4 -3L0 1Z", p.mid, p.line, 1.45);
			shape$1(c, "M-7 0Q-9 5 1 11Q7 6 7 2Q3 7 2 7Q-3 4 -7 0Z", p.light);
			shape$1(c, "M-7 2Q-5 6 2 10", void 0, p.dark, 1.05);
			c.restore();
		}
		c.translate(5, 20);
		shape$1(c, "M-3 38Q0 43 -5 51Q5 50 8 43Q8 40 4 38Z", p.mid, p.line, 1.1);
		shape$1(c, "M-4 37Q0 39 6 36L6 40Q1 43 -4 40Z", "#ba655d", "#794e4e", 1);
		c.restore();
	}
	function sideLocks(c, hair, p, turn) {
		const sheen = wash$1(c, -33, -22, 26, 57, p.light, p.mid, p.dark);
		if (hair === "twin") for (const side of [-1, 1]) {
			c.save();
			c.translate(side * (48 - turn * 6) - turn * 7, -24 + side * turn * 5);
			c.scale(side, 1);
			shape$1(c, "M-10 -9C-11 -24 9 -29 17 -16C26 -15 26 2 16 6C25 9 22 23 12 29Q13 20 6 15C-2 10 -2 3 -10 -9Z", sheen, p.line, 1.9);
			shape$1(c, "M-8 -11C-10 -23 8 -25 14 -15C5 -20 -3 -14 -5 -7Z", p.light);
			shape$1(c, "M1 -16Q13 -15 17 -6M6 -18Q17 -16 18 -11", void 0, p.dark, 1.1);
			shape$1(c, "M2 3Q9 1 12 4L10 9Q7 7 2 8Z", "#d3ae70", "#7d5a54", .85);
			shape$1(c, "M8 8Q12 20 7 30Q12 27 13 21L14 31Q19 21 12 9Z", "#b26567", "#89565b", .8);
			oval$1(c, 11, 7, 2.5, 2.5, "#add4bb");
			c.restore();
		}
		else if (hair === "pony") {
			c.save();
			c.translate(-turn * 15 - 2, -5);
			c.scale(1.06, 1.3);
			shape$1(c, "M-10 -43C-26 -59 -48 -41 -48 -24C-55 -5 -66 6 -62 21Q-59 13 -54 13C-58 25 -53 34 -61 40C-45 44 -34 31 -35 19C-29 6 -18 7 -14 -7Q-9 -20 -4 -27Z", sheen, p.line, 2);
			shape$1(c, "M-13 -43C-29 -50 -42 -38 -44 -24Q-45 -8 -53 1Q-45 -3 -41 -14C-36 -30 -31 -42 -13 -43Z", p.light);
			shape$1(c, "M-47 0Q-58 20 -49 29M-41 -22Q-44 -10 -47 -6", void 0, p.light, 1.25);
			shape$1(c, "M-1 -42C-15 -43 -20 -26 -31 -24Q-22 -22 -21 -24Q-22 -19 -26 -15C-11 -24 -12 -36 -1 -37Z", "#83b5ae", "#496c71", .9);
			c.restore();
		} else if (hair === "silver" || hair === "wave") {
			c.save();
			c.translate(-turn * 4, -1);
			c.scale(1.02, hair === "silver" ? 1.27 : 1.11);
			const mane = hair === "silver" ? "M-32 -25C-60 -3 -45 28 -58 55Q-49 54 -44 46Q-48 61 -42 66Q-41 56 -28 53Q-19 53 -14 36H18Q27 58 41 60Q36 54 39 48Q43 53 51 53C46 43 52 36 48 23Q49 -4 34 -26Z" : "M-32 -24C-53 -21 -55 0 -48 12C-42 27 -66 27 -57 45Q-59 36 -51 37C-56 56 -40 62 -28 53Q-38 55 -37 47Q-27 49 -18 36H16Q28 47 25 55Q41 60 46 45Q52 50 49 55C62 46 58 37 52 31C46 21 54 16 52 5Q50 -16 34 -23Z";
			if (hair === "wave") for (const side of [-1, 1]) {
				c.save();
				c.translate(side * (35 - turn * 3), 0);
				c.scale(side, side > 0 ? 1 : .88);
				shape$1(c, "M-6 0C22 7 -2 26 14 38C32 50 13 58 19 70Q21 76 27 73C24 83 9 81 6 71Q2 65 9 57Q18 49 7 46C-11 40 -5 27 -4 21Q0 13 -6 8Z", sheen, p.line, 1.6);
				shape$1(c, "M8 9Q13 16 7 27Q4 33 8 38M19 48Q23 52 16 59Q9 67 15 74", void 0, p.light, 2);
				c.restore();
			}
			shape$1(c, mane, sheen, p.line, 1.85);
			shape$1(c, "M-38 3Q-40 21 -45 31Q-49 42 -47 46M35 15Q45 31 41 39", void 0, p.light, 2);
			c.restore();
		}
	}
	function knot(c, p, x, compact) {
		c.save();
		c.translate(x, compact ? -40 : -54);
		c.rotate(-.19);
		if (compact) c.scale(.7, .7);
		shape$1(c, "M-16 3C-24 -13 -11 -23 2 -19C18 -22 25 -7 14 4Q1 10 -16 3Z", wash$1(c, -6, -19, 3, 6, p.light, p.mid, p.dark), p.line, 1.8);
		shape$1(c, "M-14 -2C-17 -14 -3 -21 5 -15Q-8 -15 -10 -4ZM0 -16Q12 -17 16 -7Q8 -12 4 -11Z", p.light);
		shape$1(c, "M-13 3Q0 -3 13 -10M-7 4Q8 0 14 -7", void 0, p.dark, 1.1);
		shape$1(c, "M-17 3Q-1 6 13 1L14 6Q-2 11 -14 8Z", "#8db9ab", "#4a6e70", .95);
		pin(c, 7, 2);
		c.restore();
	}
	const jaws = {
		oval: "M-42 -10C-43 10 -41 28 -25 40C-15 47 -5 51 1 52C14 49 33 38 40 23C45 10 42 -2 39 -12Z",
		square: "M-43 -10C-45 6 -42 26 -36 35Q-24 47 -10 49Q2 53 14 47C29 42 37 36 41 26Q45 9 40 -13Z",
		round: "M-43 -11C-48 5 -48 21 -38 34C-30 46 -12 51 0 52C16 52 36 43 42 29Q50 10 41 -12Z",
		heart: "M-44 -11C-49 7 -45 24 -33 33Q-14 43 -2 53Q3 55 9 49C27 37 42 30 43 13Q45 1 39 -13Z"
	};
	const profileJaws = {
		oval: "M-33 -22Q-39 9 -22 30Q-8 42 11 49Q21 54 32 45Q39 39 38 34Q46 32 44 25Q53 24 49 20L43 15Q47 4 39 -13Z",
		square: "M-34 -22Q-41 14 -24 32Q-10 43 9 48Q28 51 37 42Q40 37 39 33Q46 32 44 25Q53 24 49 20L43 15Q47 4 39 -13Z",
		round: "M-34 -22Q-42 12 -25 33Q-11 50 15 52Q32 53 40 41Q45 35 43 28Q53 24 49 20L43 15Q47 4 39 -13Z",
		heart: "M-34 -22Q-40 12 -24 30Q-9 38 12 51Q18 58 26 48Q39 41 39 33Q46 32 44 25Q53 24 49 20L43 15Q47 4 39 -13Z"
	};
	function ear(c, x, y, scaleX, p) {
		c.save();
		c.translate(x, y);
		c.scale(scaleX, 1);
		shape$1(c, "M5 -6C-1 -15 -14 -11 -12 -1C-11 7 -3 12 4 9Q8 7 7 3Z", p.base, p.line, 1.35);
		shape$1(c, "M-8 -4Q-4 -8 1 -2Q-6 -4 -4 2Q-1 4 1 3", void 0, p.line, 1.15);
		c.restore();
	}
	function blush(c, x, y, width, color) {
		c.save();
		c.translate(x, y);
		c.scale(width, 4.5);
		const g = c.createRadialGradient(0, 0, 0, 0, 0, 1);
		g.addColorStop(0, color + "84");
		g.addColorStop(.58, color + "53");
		g.addColorStop(1, color + "00");
		oval$1(c, 0, 0, 1, 1, g);
		c.restore();
	}
	const eyeShapes = {
		calm: "M-11 -3Q-3 -9 7 -4Q10 -3 11 -1Q9 5 2 6Q-6 7 -11 -3Z",
		keen: "M-12 -6Q-4 -8 6 -3Q9 -2 11 0Q6 6 0 5Q-7 4 -12 -6Z",
		apricot: "M-11 -2C-7 -10 2 -10 8 -5Q11 -2 11 0Q9 7 1 8Q-8 8 -11 -2Z",
		smile: "M-11 -1Q-2 -9 8 -3Q10 -2 10 0Q5 4 0 4Q-7 4 -11 -1Z",
		peach: "M-12 -7Q-7 -4 -2 -6Q6 -7 11 0Q6 6 0 6Q-7 6 -12 -7Z"
	};
	const lids = {
		calm: "M-14 -7Q-10 -4 -8 -5Q1 -11 10 -3Q12 -1 12 1Q3 -7 -4 -4Q-10 0 -14 -7Z",
		keen: "M-15 -9Q-11 -7 -8 -7Q2 -7 12 0Q1 -4 -4 -4Q-12 -4 -15 -9Z",
		apricot: "M-14 -6Q-11 -4 -9 -6Q0 -14 9 -5Q12 -2 12 1Q5 -8 -1 -6Q-7 -6 -10 -1Q-12 -2 -14 -6Z",
		smile: "M-14 -3Q-11 -2 -8 -4Q1 -11 9 -3L11 0Q4 -5 -2 -3Q-8 -2 -10 1Q-13 0 -14 -3Z",
		peach: "M-16 -9Q-11 -7 -7 -7Q6 -11 12 1Q5 -6 -1 -4Q-10 -1 -16 -9Z"
	};
	function eye(c, face, x, y, sx, sy, gaze, lightSide, closed = false) {
		const variant = face.eyes;
		c.save();
		c.translate(x, y);
		c.scale(sx, sy);
		if (closed) {
			shape$1(c, "M-13 -1Q-10 1 -8 1C-2 4 6 4 11 0C9 5 2 7 -6 5Q-11 4 -13 -1Z", "#533d40");
			shape$1(c, "M-10 0Q-4 -3 3 -2", void 0, illustratedSkinTones[face.skin].line, .8);
			c.restore();
			return;
		}
		if (variant === "smile") {
			shape$1(c, "M-13 0Q-11 1 -9 -2C-3 -8 5 -8 11 0Q12 1 10 1Q1 -4 -7 1Q-11 5 -13 0Z", "#533d40");
			shape$1(c, "M-9 3Q-4 5 -1.5 3.5", void 0, "#bc8179", 1.02);
			c.restore();
			return;
		}
		shape$1(c, eyeShapes[variant], "#fff9e9", "#956f68", .96);
		c.save();
		c.clip(paths$1.get(eyeShapes[variant]));
		const palette = irisPaint(variant, face.irisColor);
		c.translate(gaze, 0);
		oval$1(c, 0, .4, 6.9, 8.3, wash$1(c, 0, -6, 0, 7, ...palette));
		oval$1(c, 0, -.55, 3.2, 4.7, "#342d34");
		shape$1(c, "M-4.1 3.8Q-.6 7.4 4.8 3.2Q3 6.9 -.4 6.8Q-2.5 6.5 -4.1 3.8Z", palette[2]);
		oval$1(c, lightSide * 2.45, -3.05, 2.05, 1.95, "#fffdf2", -.35 * lightSide);
		oval$1(c, -lightSide * 3, 2.9, .92, .86, "#fff6da");
		c.restore();
		shape$1(c, lids[variant], "#403138");
		shape$1(c, "M-10 -4Q-13 -5 -13 -7.1", void 0, "#64454a", 1.2);
		shape$1(c, "M-7.3 5.1Q-4.3 7.1 -.8 7", void 0, "#c18c80", .85);
		c.restore();
	}
	const brows = {
		calm: "M-10 0Q-2 -4 8 -1Q9 0 8 1Q1 -1 -7 1Z",
		keen: "M-11 -4Q-3 -5 9 1Q9 3 6 3Q-2 -1 -10 -1Z",
		apricot: "M-10 1Q-6 -6 3 -5Q7 -4 8 -2Q-2 -5 -8 1Z",
		smile: "M-9 0Q-2 -7 7 -3Q10 -1 9 0Q1 -4 -7 1Z",
		peach: "M-11 -1Q-6 -1 -1 -4Q5 -7 9 -3Q4 -4 0 -1Q-6 2 -11 -1Z"
	};
	function brow(c, face, x, y, sx, p) {
		c.save();
		c.translate(x, y);
		c.scale(sx, 1);
		shape$1(c, brows[face.eyes], p.line);
		c.restore();
	}
	function faceArt(c, face, turn, profile, lightSide, eyesClosed) {
		const skin = illustratedSkinTones[face.skin];
		c.save();
		c.translate(turn * 4, 0);
		const jaw = profile ? profileJaws[face.shape] : jaws[face.shape];
		c.save();
		if (!profile) c.transform(1, 0, turn * .26, 1, 0, 0);
		shape$1(c, jaw, wash$1(c, -19, -8, 17, 54, skin.shadow, skin.light, skin.base), skin.line, 1.65);
		c.restore();
		const eyebrow = hairPaint(face.hair);
		const smiling = face.eyes === "smile" && !eyesClosed;
		if (profile) {
			blush(c, 19, 25, 11, skin.blush);
			eye(c, face, 28, 12, .71, 1.01, 1.8, lightSide, eyesClosed);
			brow(c, face, 28, .5, .71, eyebrow);
			shape$1(c, "M45 25Q43 26 42 25.4", void 0, skin.line, .95);
			shape$1(c, smiling ? "M31 31.3Q36 33 41.4 30.4Q39 36 36 36Q33 35 31 31.3Z" : "M32 31.8Q36 33.5 41 30.8", smiling ? "#b67770" : void 0, "#945f5a", 1.35);
			shape$1(c, "M35.4 35.8Q37 36.4 38.8 35.2", void 0, skin.light, 1);
		} else {
			const near = -16.8 + turn * 14, far = 16.8 + turn * 17;
			const farWidth = 1 - turn * .56;
			const gaze = turn * 2.8;
			const eyeY = 13.6;
			blush(c, near - 6, 26, 11.5, skin.blush);
			blush(c, far + 4, 25 - turn * 1.8, 11 - turn * 5, skin.blush);
			eye(c, face, near, eyeY, 1.07, 1.1, gaze, lightSide, eyesClosed);
			eye(c, face, far, eyeY - turn * 2.8, -1.07 * farWidth, 1.1 - turn * .24, -gaze, -lightSide, eyesClosed);
			brow(c, face, near, .7, .98, eyebrow);
			brow(c, face, far, .7 - turn * 1.8, -farWidth, eyebrow);
			c.save();
			c.translate(turn * 26, 0);
			shape$1(c, "M-.4 23Q-1.4 25 1.8 24.8", void 0, skin.line, 1.12);
			oval$1(c, -1.1, 22.3, 1.25, .75, skin.light);
			c.restore();
			c.save();
			c.translate(turn * 16.3, 0);
			c.scale(1 - turn * .16, 1);
			shape$1(c, smiling ? "M-6.8 32.6Q-.2 34.9 6.9 32.2Q5.4 39.2 .5 39.2Q-4.5 39.2 -6.8 32.6Z" : "M-5.9 33.4Q-1.1 36 5.9 32.9", smiling ? "#b67770" : void 0, "#945f5a", 1.35);
			shape$1(c, "M-1.9 37Q.6 38.1 3.5 36.6", void 0, skin.light, 1.05);
			c.restore();
		}
		c.restore();
	}
	const fringes = {
		knot: "M-49 20Q-59 7 -54 -14C-52 -43 -31 -56 -6 -55C24 -63 53 -43 53 -16Q60 0 46 21Q50 8 42 -4Q34 -6 26 -24C26 -14 28 -8 20 -4Q19 -16 7 -24C12 -7 -5 -2 -10 1Q-6 -6 -6 -12C-18 -4 -30 0 -35 13Q-34 4 -30 -4C-41 5 -36 21 -44 28Q-42 19 -46 10Z",
		short: "M-52 21Q-53 12 -49 4L-58 9Q-51 0 -53 -9L-59 -5Q-55 -20 -47 -26L-53 -26Q-44 -47 -22 -50Q-31 -52 -33 -54Q-16 -57 -6 -54Q2 -62 13 -60Q10 -57 10 -54C32 -57 49 -39 50 -29L56 -30L53 -23Q61 -14 57 -5L52 -9Q58 4 47 18Q48 3 39 -4L38 3Q26 -7 25 -19L21 -9Q14 -16 11 -27Q7 -11 -4 -5Q-1 -12 -3 -15Q-9 -3 -26 1L-21 -7Q-31 -4 -34 8L-37 1Q-40 12 -46 23L-45 12Z",
		silver: "M-47 27C-58 17 -57 -4 -53 -22C-49 -47 -30 -57 -6 -53C22 -62 47 -44 53 -24Q61 -5 48 15Q46 22 49 28Q39 23 41 9Q43 -7 23 -26Q25 -8 12 0Q15 -9 10 -19C7 -10 -3 -4 -15 -2Q-7 -7 -5 -13Q-20 -8 -30 0Q-40 10 -36 24Q-45 20 -44 8Q-49 18 -47 27Z",
		twin: "M-50 23Q-56 9 -51 -8C-54 -39 -35 -56 -7 -54C18 -63 46 -46 51 -22Q59 -2 46 23Q47 8 40 1Q36 1 33 7Q30 0 31 -9L26 -3Q19 -5 17 -13Q12 -7 5 -8Q2 -12 2 -19Q-4 -9 -12 -5Q-18 -4 -23 -4L-18 -11Q-29 -8 -34 1Q-37 5 -39 12Q-40 8 -40 5Q-46 12 -44 23L-48 19Z",
		braid: "M-49 23Q-55 15 -52 -2Q-58 -21 -45 -38C-34 -52 -17 -59 1 -54C32 -60 51 -38 52 -18Q57 -1 46 22Q46 7 38 -2Q25 -8 22 -22Q16 -12 4 -10Q11 -16 11 -23Q-1 -7 -24 -3Q-18 -7 -15 -13Q-26 -7 -35 4Q-39 11 -37 23Q-43 17 -44 9Q-48 16 -49 23Z",
		pony: "M-50 24Q-56 12 -52 -6Q-54 -35 -35 -46Q-21 -58 -3 -54C24 -64 53 -43 52 -18Q57 0 46 23Q46 7 37 -2Q25 -7 22 -24Q22 -12 14 -6Q12 -15 4 -21Q6 -6 -10 5Q-7 -4 -10 -9Q-20 -2 -31 2L-27 -4Q-40 6 -39 19L-43 14Q-47 20 -48 27Z",
		wave: "M-47 30C-57 27 -58 15 -52 6C-60 -8 -51 -26 -45 -31Q-39 -51 -13 -54Q-6 -55 -1 -52C21 -63 51 -43 51 -27Q61 -15 53 0C45 15 55 22 47 32Q48 26 42 21Q35 16 39 5Q42 -6 29 -13Q20 -19 20 -26Q19 -15 11 -10Q12 -16 8 -19C8 -5 -10 1 -21 -1Q-11 -4 -10 -11C-23 -7 -29 0 -32 8Q-36 18 -44 17Q-49 20 -47 30Z"
	};
	function backCap(c, p, hair, rear) {
		shape$1(c, hair === "short" ? "M-48 -6C-59 6 -46 23 -48 32L-41 28Q-42 38 -30 44L-31 37Q-22 47 -14 47L-14 43Q-5 53 2 49Q14 47 20 40L19 46Q29 43 36 34L36 39Q50 33 48 23Q56 20 52 4Q58 -10 44 -23Z" : "M-48 -9C-56 1 -51 22 -43 28Q-44 36 -38 41Q-35 34 -32 35Q-24 45 -12 47Q-13 42 -11 40Q-1 50 10 47Q9 43 11 40Q25 46 34 37Q32 35 35 30Q39 34 41 37Q49 28 48 21Q55 13 52 -4Q50 -20 39 -24Z", wash$1(c, -42, -9, 30, 49, p.mid, p.dark, p.line), p.line, 1.85);
		if (rear) {
			shape$1(c, "M-43 -13Q-50 2 -40 21Q-34 33 -35 37Q-37 30 -41 27Q-53 11 -46 -9ZM-12 12Q-16 30 -6 41Q-9 35 -7 28Z", p.mid);
			shape$1(c, "M-40 6Q-40 18 -32 25M33 13Q31 27 23 33M-27 28Q-21 35 -17 37", void 0, p.light, 1.1);
		}
	}
	const hairHighlights = {
		knot: "M-44 -22C-34 -48 -10 -52 -1 -46C-12 -47 -31 -38 -39 -25L-36 -33Q-41 -28 -44 -22ZM6 -45Q32 -44 41 -21Q28 -37 12 -39Q20 -35 21 -30Q16 -39 6 -45Z",
		short: "M-47 -22Q-36 -46 -14 -46L-20 -41Q-31 -38 -38 -29L-36 -36ZM-8 -43Q4 -51 14 -46L8 -42L9 -38Q1 -41 -7 -35ZM19 -42Q38 -39 44 -22Q34 -32 26 -32L27 -35Z",
		silver: "M-47 -18C-41 -42 -20 -52 -3 -47C-20 -47 -29 -38 -37 -26Q-34 -35 -29 -38Q-41 -30 -47 -18ZM2 -46C20 -52 42 -32 43 -22Q30 -38 13 -40Q23 -35 25 -28Q17 -40 2 -46Z",
		twin: "M-43 -24Q-31 -47 -9 -46Q-24 -42 -34 -28Q-33 -33 -31 -36Q-40 -28 -43 -24ZM-2 -45Q9 -48 19 -43Q9 -42 7 -37Q5 -42 -2 -45ZM25 -41Q35 -38 41 -25L34 -31L35 -28Z",
		braid: "M-43 -24C-33 -47 -6 -50 6 -44Q-16 -44 -33 -27Q-30 -34 -27 -36ZM13 -44Q37 -41 43 -21Q28 -38 14 -38L20 -36Z",
		pony: "M-41 -29Q-28 -49 -7 -47Q-19 -42 -24 -36Q-24 -39 -21 -41Q-34 -36 -41 -29ZM-1 -45Q15 -50 28 -39Q14 -44 8 -38Q5 -43 -1 -45ZM30 -38Q40 -33 44 -21L38 -29Z",
		wave: "M-45 -23C-40 -37 -26 -48 -14 -46Q-27 -41 -30 -32Q-30 -36 -28 -38Q-39 -31 -45 -23ZM-5 -44Q5 -51 20 -45Q9 -46 7 -40L6 -42L3 -40ZM24 -41Q41 -35 44 -22Q37 -31 28 -33L30 -34Z"
	};
	function crown(c, hair, p, turn, back) {
		c.save();
		c.translate(-turn * 2, 0);
		const cap = wash$1(c, -21, -54, 17, 20, p.light, p.mid, p.dark);
		const front = fringes[hair];
		const d = back ? turn ? "M-50 19Q-58 4 -53 -17C-48 -41 -27 -58 -4 -54C18 -61 42 -46 48 -29Q53 -19 51 -9Q51 -2 47 5Q47 -2 45 -4Q45 10 39 15L40 8Q37 24 31 29L32 22Q25 37 11 40L13 35Q0 44 -10 42Q-21 42 -31 32Q-30 36 -31 38Q-42 32 -46 20L-47 25Z" : "M-50 17Q-59 -4 -51 -22C-42 -49 -25 -56 -4 -54C18 -61 44 -46 51 -25Q60 -4 49 20Q48 8 47 8Q46 24 37 30Q40 23 34 26Q21 42 8 42L11 37Q-2 45 -10 42Q-22 41 -33 31Q-32 36 -31 38Q-42 33 -46 19L-46 25Z" : turn > .9 ? "M-48 26C-56 14 -56 -2 -52 -19C-46 -44 -27 -55 -6 -54C19 -63 43 -49 49 -33Q58 -22 54 -11Q51 -4 47 -2Q48 -9 42 -14Q40 -8 38 -6Q39 -15 33 -23Q36 -9 27 -4Q27 -10 22 -13Q19 -3 11 1Q13 -4 12 -7Q7 -2 3 6Q-4 20 -12 26Q-11 20 -12 16Q-15 26 -24 31L-23 25Q-28 34 -36 38Q-35 34 -37 29Q-43 32 -46 30L-44 23Z" : front;
		shape$1(c, d, cap, p.line, 2.15);
		c.save();
		c.clip(paths$1.get(d));
		shape$1(c, hairHighlights[hair], p.light);
		shape$1(c, "M-40 -31Q-31 -43 -20 -45M15 -45Q23 -45 30 -41", void 0, p.glint, 1.15);
		if (back) {
			shape$1(c, "M-3 -50C-22 -38 -36 -15 -34 8C-33 19 -29 23 -29 29M-7 -44Q-26 -24 -25 -4M6 -48C22 -39 37 -17 38 2M12 -37Q29 -18 27 7M-8 19Q-5 29 1 34", void 0, p.dark, 1.35);
			shape$1(c, "M-27 -32Q-40 -14 -38 1M21 -33Q34 -19 34 -12M-18 4Q-17 17 -13 23", void 0, p.light, 1.35);
		} else if (turn > .9) {
			shape$1(c, "M9 -46C-8 -31 -16 -8 -29 -1M16 -41Q8 -33 7 -22M-32 -27C-44 -13 -36 2 -42 14M26 -39Q40 -31 42 -18M-16 5Q-21 16 -27 18", void 0, p.dark, 1.2);
			shape$1(c, "M-17 -27Q-20 -14 -27 -9M34 -34Q42 -27 45 -21", void 0, p.light, 1.5);
		} else {
			shape$1(c, "M4 -46C-11 -40 -19 -24 -31 -18M-12 -43Q-28 -35 -33 -24M12 -45Q29 -37 32 -21M-39 -14Q-44 -8 -44 -1", void 0, p.dark, 1.25);
			shape$1(c, "M-9 -34C-17 -26 -22 -17 -30 -13M17 -37Q23 -32 27 -24", void 0, p.light, 1.6);
		}
		c.restore();
		c.restore();
	}
	function flower(c, x, y) {
		c.save();
		c.translate(x, y);
		for (let i = 0; i < 5; i++) {
			c.rotate(Math.PI * .4);
			shape$1(c, "M0 0Q-4 -1 -4 -4Q-4 -7 -1 -7Q3 -6 0 0Z", "#edd4bd", "#9a7068", .65);
		}
		oval$1(c, 0, 0, 1.8, 1.8, "#d6aa5e");
		c.restore();
	}
	function drawIllustratedHead(c, face, direction, hat, eyesClosed = false) {
		c.save();
		c.translate(128, 82);
		c.lineCap = "round";
		c.lineJoin = "round";
		const mirrored = direction === "sw" || direction === "w" || direction === "nw";
		if (mirrored) c.scale(-1, 1);
		const profile = direction === "e" || direction === "w";
		const rear = direction === "n" || direction === "ne" || direction === "nw";
		const turn = profile ? 1 : direction === "s" || direction === "n" ? 0 : .58;
		const p = hairPaint(face.hair, face.hairColor);
		sideLocks(c, face.hair, p, turn);
		backCap(c, p, face.hair, rear);
		if (rear) {
			if (turn) {
				const skin = illustratedSkinTones[face.skin];
				shape$1(c, "M24 -28Q42 -27 49 -10Q53 -2 50 10Q56 18 52 20L49 21Q50 29 43 33Q36 40 28 39L21 30Z", wash$1(c, 46, 0, 36, 34, skin.shadow, skin.base), skin.line, 1.45);
				shape$1(c, "M46 7Q50 10 50 14Q51 8 46 5Z", "#403138");
				blush(c, 46, 21, 5, skin.blush);
			}
			crown(c, face.hair, p, turn, true);
		} else {
			if (!profile) ear(c, 42 + turn * 2, 16, -.8, illustratedSkinTones[face.skin]);
			faceArt(c, face, turn, profile, mirrored ? 1 : -1, eyesClosed);
			if (!profile) ear(c, -40 + turn * 7, 16, .85, illustratedSkinTones[face.skin]);
			crown(c, face.hair, p, turn, false);
			if (profile) ear(c, -8, 15, .74, illustratedSkinTones[face.skin]);
		}
		if (face.hair === "braid") {
			c.save();
			c.translate(rear ? -turn * 23 : -40 - turn * 4, rear ? 35 : 24);
			c.rotate(rear ? .04 : -.12);
			braid(c, 0, 0, p);
			c.restore();
		}
		if (face.hair === "twin") for (const side of [-1, 1]) {
			if (profile && side > 0) continue;
			c.save();
			c.translate(side * (49 - turn * 7) - turn * 8, -17 + side * turn * 5);
			c.scale(side, 1);
			shape$1(c, "M1 0C0 15 16 24 11 38Q18 36 18 28C17 19 7 11 6 0Z", "#d99389", "#9c6469", .85);
			shape$1(c, "M6 2Q8 11 14 16Q17 19 16 23", void 0, "#f3cbb1", 1.1);
			shape$1(c, "M3 0Q10 8 6 18Q4 24 9 30Q2 29 2 23Q-1 18 2 11Q3 7 0 3Z", "#9ec5b5", "#527a79", .85);
			oval$1(c, 2, 0, 3, 3, "#e4c182");
			oval$1(c, 2, -.3, 1.8, 1.8, "#8bb7a8");
			c.restore();
		}
		if (face.hair === "knot") knot(c, p, -turn * 23 - 6, hat);
		if (!hat) {
			if (face.hair === "wave") {
				flower(c, -37 - turn * 2, -17);
				flower(c, -43, -9);
			}
			if (face.hair === "silver") {
				c.save();
				c.translate(-37, -16);
				shape$1(c, "M-4 -3Q3 -2 12 -7M-2 0Q4 0 12 -4", void 0, "#92785f", 1.7);
				shape$1(c, "M-4 -4Q3 -3 12 -8M-2 -1Q4 -1 12 -5", void 0, "#e8c887", 1.35);
				oval$1(c, -4.5, -2, 2.4, 3.1, "#b1d8cf", -.55);
				c.restore();
			}
		}
		c.restore();
	}
	//#endregion
	//#region src/components/cultivation/illustratedBody.ts
	const ink = "#354b4a";
	const gold = "#dcbf7d";
	const paleGold = "#ffecb3";
	const facing = {
		s: 0,
		se: 1,
		e: 2,
		ne: 3,
		n: 4,
		nw: -3,
		w: -2,
		sw: -1
	};
	const paths = new Map();
	function path(d) {
		let p = paths.get(d);
		if (!p) {
			p = new Path2D(d);
			paths.set(d, p);
		}
		return p;
	}
	function shape(c, d, fill, edge, weight = 1.25) {
		const p = path(d);
		c.fillStyle = fill;
		c.fill(p);
		if (edge) {
			c.lineWidth = weight;
			c.strokeStyle = edge;
			c.stroke(p);
		}
	}
	function stroke(c, d, color, width = 1) {
		c.lineWidth = width;
		c.strokeStyle = color;
		c.stroke(path(d));
	}
	function oval(c, x, y, rx, ry, fill) {
		c.beginPath();
		c.ellipse(x, y, rx, ry, 0, 0, Math.PI * 2);
		c.fillStyle = fill;
		c.fill();
	}
	function wash(c, x, y, x2, y2, ...colors) {
		const paint = c.createLinearGradient(x, y, x2, y2);
		colors.forEach((color, i) => paint.addColorStop(i / (colors.length - 1), color));
		return paint;
	}
	function mix(hex, target, amount) {
		return "rgb(" + [
			1,
			3,
			5
		].map((i) => Math.round(parseInt(hex.slice(i, i + 2), 16) * (1 - amount) + parseInt(target.slice(i, i + 2), 16) * amount)).join(",") + ")";
	}
	function silk(dye, robe) {
		const base = robe ? dye && /^#[0-9a-f]{6}$/i.test(dye) ? dye : "#418e89" : "#73828d";
		return {
			light: mix(base, "#fff4cf", .68),
			soft: mix(base, "#d7eece", .29),
			base,
			shade: mix(base, "#233845", .4),
			dark: mix(base, "#182832", .62)
		};
	}
	function cloud(c, x, y, scale, pigment) {
		c.save();
		c.translate(x, y);
		c.scale(scale, scale);
		stroke(c, "M-13 3 Q-10 1 -6 2 C-10 -4 -1 -8 1 -2 C4 -6 9 -4 8 0 Q12 0 15 -3 M-4 4 Q1 2 5 4 Q9 6 13 3", pigment, 1.1);
		c.restore();
	}
	function boot(c, rear, profile, direction, color) {
		shape(c, "M-6 -27 Q1 -30 7 -25 L5 -13 Q7 -11 6 -4 L-6 -3 Q-8 -11 -6 -17 Z", wash(c, -7, -18, 7, -14, color.shade, color.soft, color.shade), ink);
		c.save();
		c.scale(direction < 0 ? -1 : 1, 1);
		const side = profile > .9;
		shape(c, side ? "M-6 -14 Q0 -12 5 -14 Q5 -9 7 -7 Q11 -5 15 -5 Q19 -8 17 -3 Q16 1 9 1 L-6 1 Q-9 0 -8 -3 Z" : "M-6 -14 Q0 -12 6 -14 L7 -6 Q11 -4 9 -1 Q8 2 -7 1 Q-11 0 -10 -4 Q-10 -7 -7 -8 Z", wash(c, -6, -16, 5, 0, "#63767a", "#3e5157", "#273b43"), "#304249", 1.4);
		stroke(c, "M-6 -12 Q1 -10 6 -12 M-5 -4 Q-2 -5 0 -9 Q1 -5 5 -5", "#c7baa0", .95);
		stroke(c, side ? "M-6 -1 L7 -1 Q13 0 16 -4" : rear ? "M-8 -1 Q-1 1 8 -1" : "M-9 -2 Q-4 0 2 -1 Q6 -1 8 -3", "#e0cfab", 1.1);
		c.restore();
	}
	function fisherLeg(c, cloth, profile, direction) {
		c.save();
		c.scale(direction < 0 ? -1 : 1, 1);
		shape(c, "M-10 -53 Q-3 -56 9 -52 Q13 -44 11 -34 Q11 -28 6 -24 Q0 -21 -6 -25 Q-13 -28 -13 -36 Z", wash(c, -12, -46, 11, -30, cloth.soft, cloth.base, cloth.dark), ink, 1.3);
		stroke(c, "M-7 -47 Q-9 -36 -5 -32 M6 -44 Q5 -35 2 -30", cloth.shade, 1.1);
		shape(c, "M-7 -27 Q0 -24 7 -27 L5 -8 L-5 -7 Z", wash(c, -6, -18, 6, -16, "#866c50", "#d2b980", "#987b55"), "#675841", 1.1);
		stroke(c, "M-5 -24 L5 -18 L-5 -14 L4 -10 M6 -24 L-5 -19 L4 -15", "#f1d8a2", 1.35);
		shape(c, "M-6 -11 Q0 -8 6 -12 L6 -7 " + (profile > .8 ? "Q8 -6 14 -5 Q19 -3 16 0 Q8 3 -6 1" : "Q8 -7 10 -3 Q12 2 4 2 Q-4 3 -8 0") + " Q-10 -4 -6 -11 Z", wash(c, -7, -10, 9, 1, "#a78c62", "#7a6448", "#675744"), "#514a3b", 1.4);
		stroke(c, "M-5 -8 Q0 -6 5 -8 M-4 -5 Q0 -7 4 -3", "#dcc28c", 1.3);
		c.restore();
	}
	function bambooSprig(c, x, y, scale, angle) {
		c.save();
		c.translate(x, y);
		c.rotate(angle);
		c.scale(scale, scale);
		stroke(c, "M0 6 Q2 -3 1 -13 M1 -2 L7 -7 M1 -6 L-3 -10", gold, 1.15);
		shape(c, "M2 -8 Q-3 -12 -3 -17 Q2 -15 2 -8 Z M4 -4 Q6 -10 12 -11 Q10 -6 4 -4 Z M0 1 Q-6 -1 -7 -7 Q-2 -5 0 1 Z", paleGold);
		c.restore();
	}
	function bambooBoot(c, color, rear, profile, direction) {
		shape(c, "M-8 -46 Q0 -49 9 -43 L6 -25 L-7 -24 Z", color.dark, ink);
		boot(c, rear, profile, direction, color);
		shape(c, "M-8 -34 L0 -31 L7 -35 L6 -15 Q0 -11 -6 -15 Z", wash(c, -8, -29, 6, -15, "#283d39", "#506257", "#2b3c39"), ink, 1.1);
		stroke(c, "M-7 -32 L0 -29 L7 -33 M-6 -16 Q0 -14 5 -17", gold, 1.15);
	}
	function bambooCoat(c, color, rear, turn, swing, seated = false) {
		if (!seated) {
			c.save();
			c.rotate(swing * .029);
			shape(c, "M-17 28 Q-23 54 -26 66 Q-16 72 -4 68 L0 53 L5 68 Q19 72 26 65 L18 28 Z", wash(c, -22, 40, 22, 66, "#ded9b9", "#fff0d0", "#a8b7a3"), ink, 1.3);
			for (const side of [-1, 1]) {
				c.save();
				c.scale(side, 1);
				shape(c, "M5 30 L19 28 Q20 47 27 64 L32 74 L20 72 L14 79 Q13 62 9 52 Z", wash(c, 5, 38, 26, 73, color.dark, color.base, color.shade), ink, 1.25);
				stroke(c, "M8 34 Q17 62 16 73 L20 69 L28 71", gold, 1);
				bambooSprig(c, 20, 64, .48, -.4);
				c.restore();
			}
			c.restore();
		}
		jacket(c, silk("#dbd8b7", true), rear, turn, true);
		belt(c, color, rear, turn, swing);
	}
	function bambooMantle(c, cloth, rear, turn, swing) {
		c.save();
		c.translate(-turn * 4, 0);
		c.scale(1 - Math.abs(turn) * .18, 1);
		c.rotate(swing * .025);
		if (rear) {
			shape(c, "M-10 -9 Q-25 -7 -32 7 L-43 32 L-26 27 Q-14 37 -6 40 L0 49 L7 41 Q19 39 26 29 L42 33 Q36 20 33 8 Q28 -6 10 -10 Z", wash(c, -26, -2, 18, 41, cloth.soft, cloth.base, cloth.dark), ink, 1.45);
			stroke(c, "M-38 28 L-25 23 Q-12 34 -6 35 L0 43 L7 36 Q19 34 24 25 L37 29", gold, 1.55);
			bambooSprig(c, -3, 26, .99, -.33);
			bambooSprig(c, 6, 23, .68, .55);
		} else {
			for (const side of [-1, 1]) {
				c.save();
				c.scale(side, 1);
				shape(c, "M5 -8 Q19 -11 30 -1 Q32 6 36 15 L43 30 L30 25 L29 34 L21 29 L14 41 Q15 25 9 15 L2 3 Z", wash(c, 5, -4, 31, 31, cloth.soft, cloth.base, cloth.dark), ink, 1.45);
				stroke(c, "M7 -5 Q11 6 15 15 Q18 24 16 34 L21 26 L27 30 L28 22 L38 26", gold, 1.3);
				bambooSprig(c, 25, 15, .54, .38);
				c.restore();
			}
			stroke(c, "M-8 -5 Q0 8 8 -5", gold, 1.7);
			shape(c, "M0 0 L3 4 L0 9 L-3 4 Z", "#c4ecd7", "#6d8c6c", 1);
		}
		c.restore();
	}
	function fisherTunic(c, cloth, rear, turn, swing) {
		c.save();
		c.rotate(swing * .017);
		shape(c, "M-10 -9 Q-22 -7 -25 4 Q-25 15 -19 29 Q-16 37 -22 49 L-28 61 Q-20 68 -6 67 L0 61 L4 68 Q18 68 27 60 Q22 53 20 45 Q16 36 20 25 Q25 12 24 2 Q20 -6 10 -9 Z", wash(c, -24, 4, 24, 50, cloth.soft, cloth.base, cloth.shade), ink, 1.55);
		shape(c, "M-13 36 Q-10 50 -20 61 Q-14 62 -9 59 Q-3 49 -5 37 Z", cloth.shade);
		stroke(c, "M-25 59 Q-17 66 -7 63 M5 64 Q16 64 24 58", cloth.light, 1.5);
		if (!rear) {
			c.save();
			c.translate(turn * 6, 0);
			shape(c, "M-10 -9 L-4 -10 Q1 2 9 8 L7 14 Q-4 9 -15 -4 Z", cloth.dark, ink, 1);
			shape(c, "M8 -11 L15 -6 Q10 8 -15 29 L-19 23 Q0 7 8 -11 Z", cloth.soft, cloth.dark, 1.2);
			stroke(c, "M12 -5 Q3 12 -16 25", cloth.light, 1.4);
			shape(c, "M-15 39 L-8 37 Q-2 44 3 58 L0 63 Q-9 57 -19 57 Q-14 49 -15 39 Z", cloth.base, cloth.shade, 1.1);
			c.restore();
		}
		shape(c, "M-18 29 Q-2 33 19 28 L18 35 Q1 40 -18 36 Z", wash(c, 0, 29, 1, 38, "#ead09a", "#b18655", "#907048"), "#725a40", 1.1);
		stroke(c, "M-16 33 Q0 37 17 31", "#e6c991", 1.1);
		if (!rear) {
			c.save();
			c.translate(-5 + turn * 8, 35);
			c.rotate(-swing * .05);
			stroke(c, "M0 0 C-15 -7 -13 6 -3 3 Q5 -3 10 -1 M0 1 Q-1 9 -8 17 L-12 21 M1 2 Q5 11 3 18 L6 25", "#775e42", 3.1);
			stroke(c, "M0 0 C-14 -6 -12 5 -3 2 M0 1 Q-1 9 -8 17 M1 2 Q5 12 3 18", "#edd098", 1.3);
			c.restore();
		}
		c.restore();
	}
	function rushCape(c, rear, turn, swing) {
		const profile = Math.abs(turn);
		c.save();
		c.rotate(swing * .022);
		c.translate(-turn * 5, 0);
		c.scale(1 - profile * .15, 1);
		const hem = rear ? "M-8 -7 Q-30 -8 -38 10 Q-39 25 -45 40 L-40 36 L-42 50 L-37 47 L-36 60 L-30 55 L-32 66 L-26 62 L-22 71 L-17 64 L-13 72 L-8 68 L-3 77 L2 69 L6 74 L10 66 L14 72 L18 64 L23 66 L25 59 L31 63 L31 54 L37 58 L36 47 L42 50 L39 41 L45 44 Q42 33 39 21 Q37 0 23 -5 Q12 -10 6 -6 Z" : "M-8 -7 Q-28 -8 -36 8 Q-38 20 -44 35 L-39 32 L-42 45 L-36 41 L-37 54 L-31 49 L-33 60 L-26 53 L-25 60 Q-16 46 -17 33 Q-16 17 -4 5 L2 4 Q15 15 17 31 Q18 46 23 53 L25 48 L31 57 L30 49 L37 53 L34 43 L42 47 L38 35 L44 38 Q39 25 36 10 Q31 -3 13 -7 Z";
		shape(c, hem, wash(c, -33, 2, 34, 50, "#d8bd82", "#b59660", "#937340", "#b3925e"), "#765c3c", 1.45);
		c.save();
		c.clip(path(hem));
		for (let i = -8; i <= 8; i++) {
			const root = i * 1.6, mid = i * 4.1, end = i * 5.9 + swing * 2;
			c.beginPath();
			c.moveTo(root, -7);
			c.quadraticCurveTo(mid, 20, end, 79);
			c.lineWidth = i % 3 === 0 ? 2.3 : 1.25;
			c.strokeStyle = i % 3 === 0 ? "#947442" : "#e1c78e";
			c.stroke();
		}
		c.restore();
		const shoulder = rear ? "M-10 -9 Q-26 -8 -34 4 L-43 24 L-35 20 L-35 26 L-29 22 L-29 29 L-22 26 L-21 32 L-14 28 L-11 35 L-6 31 L0 36 L4 31 L9 35 L14 29 L19 32 L22 26 L29 29 L29 22 L35 26 L34 20 L42 24 Q37 4 23 -5 L11 -9 Q0 -2 -10 -9 Z" : "M-10 -9 Q-27 -7 -34 4 L-43 24 L-36 21 L-36 26 L-29 21 L-28 25 L-21 17 L-19 20 Q-10 8 -4 4 L1 2 Q11 8 18 18 L20 15 L27 24 L28 19 L35 25 L34 20 L42 24 Q37 2 23 -6 L11 -9 Q0 -3 -10 -9 Z";
		shape(c, shoulder, wash(c, -25, -6, 17, 29, "#f1d59d", "#dfbe84", "#b28e56"), "#8e704a", 1.25);
		c.save();
		c.clip(path(shoulder));
		for (let i = -6; i <= 6; i++) {
			c.beginPath();
			c.moveTo(i * 1.5, -8);
			c.quadraticCurveTo(i * 4.8, 6, i * 7.5, 34);
			c.lineWidth = 1.2;
			c.strokeStyle = i % 2 ? "#ad8954" : "#f6deb1";
			c.stroke();
		}
		c.restore();
		stroke(c, rear ? "M-15 -5 Q0 4 15 -5" : "M-14 -5 Q-5 -1 -2 3 Q4 1 12 -5", "#9a744e", 3);
		stroke(c, rear ? "M-15 -6 Q0 2 15 -6" : "M-14 -6 Q-5 -2 -2 2 Q4 0 12 -6", "#edd5a2", 1.25);
		c.restore();
	}
	function skirt(c, color, rear, robe, swing) {
		c.save();
		c.translate(0, 37);
		c.rotate(swing * .024);
		if (!robe) {
			shape(c, "M-20 -1 Q-7 1 0 5 Q10 1 20 -1 L22 17 Q20 27 14 41 Q8 45 2 39 Q1 24 0 17 Q-2 27 -6 40 Q-12 44 -18 39 Q-25 15 -20 -1 Z", wash(c, -19, 0, 19, 34, "#aab7ab", "#73827e", "#465c60"), ink);
			stroke(c, "M-14 12 Q-10 21 -10 32 M13 12 Q8 24 9 32", "#ced3bb", 1.4);
			shape(c, "M-20 -6 Q-3 -1 19 -6 L25 15 Q17 22 7 20 L3 11 L0 23 Q-10 25 -25 17 Z", wash(c, -22, 0, 14, 20, "#fff3d4", "#d9d7c2", "#afbdac"), "#697a71");
			stroke(c, "M-23 14 Q-10 20 0 18 M7 15 Q15 19 22 14", "#ac9366", 1.15);
		} else {
			shape(c, "M-18 -6 C-20 5 -29 28 -33 41 Q-26 44 -19 43 Q-10 52 -1 46 Q10 53 16 47 Q25 48 32 41 Q24 13 18 -5 Z", wash(c, -30, 8, 26, 47, color.shade, color.dark, color.shade), ink, 1.4);
			shape(c, "M-12 -1 Q-9 3 2 1 Q3 21 9 44 Q5 47 1 47 L-5 44 Q-9 47 -15 45 Q-10 18 -12 -1 Z", wash(c, -10, 5, 7, 43, "#dad5b1", "#faf3d9", "#bdcbb8"), "#7d9488", .85);
			stroke(c, "M-4 5 Q-3 27 -6 39 M1 7 Q2 24 5 39", "#b1b8a2", .9);
			shape(c, "M-20 -5 Q-9 0 1 -2 Q-6 8 -5 26 L-7 38 Q-16 45 -33 40 C-27 28 -25 8 -20 -5 Z", wash(c, -34, 10, -4, 33, color.light, color.base, color.shade), ink);
			shape(c, "M9 -6 Q15 -6 21 -3 Q23 9 26 21 Q30 32 36 40 Q27 46 16 42 Q11 45 8 42 C10 25 4 13 -3 0 Z", wash(c, 0, 7, 33, 37, color.shade, color.base, color.soft), ink);
			shape(c, "M-20 0 Q-23 21 -29 37 Q-23 38 -22 36 Q-19 11 -12 0 Z", color.soft);
			shape(c, "M15 3 Q20 27 29 40 Q24 42 21 39 Q15 15 11 9 Z", color.shade);
			stroke(c, "M-31 37 Q-20 42 -9 36 M9 39 Q13 42 17 39 Q26 43 33 38", gold, 1.55);
			stroke(c, "M-30 35 Q-23 38 -21 37 M19 37 Q27 40 32 37", paleGold, .7);
			cloud(c, -19, 32, .54, "#f4dfac");
			cloud(c, 21, 32, .47, "#d9c790");
			if (!rear) {
				shape(c, "M-4 -4 Q3 -4 8 -6 Q5 15 10 31 Q15 43 14 48 L7 45 L3 52 Q2 30 -4 18 Q-9 4 -4 -4 Z", wash(c, -7, 2, 13, 43, color.soft, color.base, color.shade), color.dark, .95);
				stroke(c, "M5 3 Q1 14 8 32 Q11 40 11 44", "#e7ce94", 1.1);
			} else stroke(c, "M-1 7 Q-1 24 1 36", gold, .85);
		}
		c.restore();
	}
	function jacket(c, color, rear, turn, robe) {
		shape(c, "M-9 -9 Q-16 -8 -24 0 Q-27 11 -21 23 L-15 40 Q0 45 17 39 L22 19 Q25 7 22 0 Q15 -7 8 -9 Z", wash(c, -22, -5, 24, 36, robe ? color.soft : "#f9f0d8", robe ? color.base : "#e5dec6", robe ? color.shade : "#bbc8b8"), ink, 1.45);
		shape(c, "M-23 3 C-21 15 -13 18 -10 35 L-16 38 Q-20 23 -23 16 Z", robe ? color.shade : "#c2c7b8");
		if (Math.abs(turn) > .9) {
			c.save();
			c.scale(Math.sign(turn), 1);
			shape(c, "M5 -9 Q13 -11 18 -5 L22 1 Q20 15 13 24 L9 30 Q19 5 8 1 Z", wash(c, 10, -5, 21, 21, "#faf1d7", "#e4e7d2", "#c3ceb9"), color.shade, 1);
			stroke(c, "M17 -4 Q22 8 14 23", "#bf9e69", 1.3);
			shape(c, "M-11 -2 Q-16 1 -20 6 Q-16 8 -11 4 Q-2 9 3 17 Q1 8 -2 5 Z", robe ? color.soft : "#c5caba");
			c.restore();
		} else if (!rear) {
			c.save();
			c.translate(turn * 5, 0);
			shape(c, "M-11 -10 L-4 -11 Q-1 -2 6 7 L13 11 L8 17 Q-5 9 -15 -4 Z", wash(c, -13, -10, 8, 16, "#fff5db", "#d4dfcc"), color.dark, 1.1);
			stroke(c, "M-12 -8 Q-5 5 8 13", "#bc9a63", 1.25);
			shape(c, "M7 -11 L16 -6 C10 7 -3 20 -17 29 L-20 22 C-5 12 2 0 7 -11 Z", wash(c, 0, -10, 3, 25, "#fbf4d8", "#e0e8d4", "#ccd4bb"), color.dark, 1.25);
			stroke(c, "M13 -5 Q5 9 -17 25", "#bc9763", 1.35);
			stroke(c, "M10 -6 Q2 8 -12 18", "#fff9e9", 1.2);
			c.restore();
			stroke(c, "M12 19 Q17 22 15 29 M-11 29 Q-6 27 -1 28", robe ? color.light : "#b3bda8", 1.2);
		} else {
			shape(c, "M-19 -2 Q-11 -12 -5 -10 Q0 -5 7 -10 Q16 -8 20 -1 Q11 -2 2 8 Q-10 0 -19 -2 Z", wash(c, -18, -5, 15, 5, color.soft, color.light, color.base), color.shade, 1);
			stroke(c, "M-16 -3 Q-4 0 2 5 Q12 -2 17 -3", paleGold, 1.1);
			cloud(c, 1, 16, .62, robe ? color.light : "#9eae9f");
		}
	}
	function belt(c, color, rear, profile, swing) {
		shape(c, "M-17 30 Q1 34 18 28 L18 36 Q1 43 -17 38 Z", wash(c, -13, 29, 13, 38, color.dark, "#435658", color.dark), ink, 1.15);
		stroke(c, "M-16 32 Q0 36 17 30 M-16 36 Q0 40 17 34", gold, 1.15);
		if (rear) {
			shape(c, "M-11 38 Q-9 47 -17 58 Q-9 58 -5 50 L-5 55 Q0 46 0 38 Z", color.base, color.shade, 1);
			shape(c, "M-2 38 Q5 44 2 57 Q9 49 8 43 L12 47 Q12 42 5 37 Z", color.soft, color.shade, .9);
		} else {
			c.save();
			c.translate(6 * (1 - Math.abs(profile)) + profile * 14, 35);
			c.rotate(swing * .06);
			shape(c, "M0 -4 Q5 -4 5 0 Q4 4 0 5 Q-4 4 -5 1 Q-6 -2 0 -4 Z", gold, "#756443", 1);
			oval(c, 0, 0, 2.7, 2.3, "#9ccfbb");
			oval(c, -.6, -.75, 1.1, .7, "#f9f5d6");
			stroke(c, "M2 3 C7 7 0 12 4 16 M5 3 Q9 9 7 14", "#ac604d", 1.5);
			shape(c, "M4 15 Q10 17 6 21 Q5 24 2 24 Q-1 23 0 20 Q0 17 4 15 Z", "#b4d9c4", "#53897e", 1);
			stroke(c, "M2 20 Q3 17 5 18", "#f3f5d6", 1.1);
			c.restore();
		}
	}
	function sashEnds(c, color, swing) {
		c.save();
		c.rotate(swing * .12);
		shape(c, "M-3 -2 Q5 4 9 15 C16 28 27 22 33 21 Q29 31 18 31 C6 30 5 13 -3 4 Z", wash(c, 0, 0, 30, 27, color.shade, color.soft, color.light), color.shade, .95);
		stroke(c, "M5 9 C11 26 20 32 30 25", gold, 1.15);
		shape(c, "M-2 0 Q7 6 9 21 C9 34 16 40 23 40 L18 42 L19 46 C6 41 5 31 5 20 Q4 10 -3 5 Z", wash(c, 1, 4, 16, 42, color.dark, color.base, color.light), color.shade, 1);
		stroke(c, "M8 25 Q9 36 16 40", paleGold, .9);
		c.restore();
	}
	function basket(c, rear, profile) {
		c.save();
		c.scale(1 - profile * .17, 1);
		const wicker = "M-13 -10 Q-16 2 -12 14 Q-6 23 6 20 Q16 18 17 7 Q18 -3 12 -11 Z";
		shape(c, wicker, wash(c, -14, -10, 17, 16, "#edcd8d", "#d3a766", "#987042"), "#735738", 1.65);
		c.save();
		c.clip(path(wicker));
		for (let i = -30; i <= 24; i += 5) {
			c.beginPath();
			c.moveTo(i, -12);
			c.bezierCurveTo(i - 2, -4, i + 7, 11, i + 17, 24);
			c.lineWidth = 1.05;
			c.strokeStyle = "#927144";
			c.stroke();
			c.beginPath();
			c.moveTo(i + 10, -12);
			c.bezierCurveTo(i + 15, -3, i + 6, 10, i - 3, 22);
			c.lineWidth = 1.45;
			c.strokeStyle = "#edcb89";
			c.stroke();
		}
		stroke(c, "M-17 6 Q2 14 20 4 M-16 12 Q2 19 18 11", "#a17a43", 1);
		c.restore();
		shape(c, "M-14 -12 Q0 -7 13 -13 L15 -9 Q0 -2 -15 -8 Z", "#d1a15f", "#785a39", 1.4);
		oval(c, -.5, -11, 14, 4.6, "#816145");
		oval(c, -.5, -11.5, 10.5, 2.6, "#634e39");
		stroke(c, "M-13 -12 Q-1 -17 11 -13", paleGold, 1.25);
		shape(c, "M1 -10 Q1 -15 -5 -19 Q-5 -20 -2 -19 L2 -18 L6 -22 Q7 -17 5 -15 L4 -10 Z", wash(c, 0, -21, 2, -10, "#9eafb0", "#5e8081"), "#576e6c", .9);
		if (rear) stroke(c, "M-11 -9 Q-3 -4 10 -9", gold, .8);
		c.restore();
	}
	function sleeve(c, color, robe, side, skin, fisher) {
		c.save();
		c.scale(side, 1);
		const bell = robe ? "M-3 -4 Q7 -5 11 5 C15 17 19 26 24 31 Q19 39 7 41 Q3 36 2 30 Q-3 19 -7 11 Q-8 0 -3 -4 Z" : "M-3 -4 Q6 -6 11 4 L16 20 Q12 25 6 26 Q4 18 -6 11 Q-8 0 -3 -4 Z";
		const cuffY = robe ? 38 : 24;
		const cuffX = robe ? 15 : 11;
		c.save();
		c.translate(cuffX, cuffY);
		shape(c, "M-3 -3 Q-1 -5 2 -3 Q5 -4 6 -1 Q7 2 5 5 Q5 8 2 8 Q-2 8 -4 5 Q-6 3 -5 1 Z", wash(c, -4, -2, 5, 7, skin.light, skin.base, skin.shadow), skin.line, 1);
		stroke(c, "M-3 1 Q-1 -1 1 1 L2 3", skin.line, .8);
		c.restore();
		if (fisher) {
			shape(c, "M-4 -4 Q6 -8 11 3 Q15 9 18 19 Q15 25 6 26 L2 17 Q-6 13 -7 7 Q-9 1 -4 -4 Z", wash(c, -7, -2, 15, 22, color.soft, color.base, color.shade), ink, 1.4);
			shape(c, "M4 19 Q10 19 16 13 L19 20 Q15 25 7 28 L4 25 Z", color.light, color.dark, 1.15);
			stroke(c, "M5 22 Q12 21 17 16", color.base, 1.2);
			c.restore();
			return;
		}
		shape(c, bell, wash(c, -5, 0, 20, 33, robe ? color.light : "#fff0d4", robe ? color.soft : "#efe6cd", robe ? color.base : "#c6cebb"), ink, 1.35);
		if (robe) {
			shape(c, "M0 1 Q10 6 13 18 Q10 15 5 11 Q4 7 0 1 Z", color.light);
			shape(c, "M4 29 Q13 29 21 24 L25 32 Q21 39 7 42 Z", wash(c, 6, 31, 23, 38, "#f2e7c7", "#cedbc4", "#99b6a7"), color.shade, 1.05);
			stroke(c, "M6 31 Q14 33 22 27 M8 38 Q16 38 23 32", gold, 1.45);
			cloud(c, 12, 26, .36, color.light);
		} else {
			shape(c, "M4 21 Q10 20 16 16 L18 23 Q13 27 6 29 Z", color.shade, ink, 1);
			stroke(c, "M6 24 Q13 23 17 19", gold, 1.3);
		}
		c.restore();
	}
	function hat(c, yaw, rear) {
		c.save();
		c.translate(128 + Math.sin(yaw) * 2, 0);
		const tilt = Math.sin(yaw);
		c.rotate(tilt * .042);
		shape(c, "M-65 49 C-59 43 -36 36 -10 32 C11 29 43 32 65 41 Q76 45 65 50 C44 61 15 64 -13 64 C-38 64 -65 59 -69 54 Q-71 51 -65 49 Z", wash(c, -48, 38, 18, 65, "#e5c58e", "#8a633e", "#715034"), "#674d38", 1.7);
		stroke(c, "M-64 53 C-39 62 -5 65 25 60 Q54 57 65 49", "#cfa76f", 1.7);
		c.translate(-tilt * 3, rear ? 1 : 0);
		shape(c, "M-67 50 Q-48 41 -31 26 Q-14 12 -5 7 Q1 4 8 10 Q22 23 36 31 Q53 39 67 42 C57 47 44 50 33 51 C1 57 -34 59 -67 53 Q-70 52 -67 50 Z", wash(c, -33, 9, 31, 55, "#ffebbd", "#ead09a", "#d8af73", "#b98a56"), "#765739", 1.45);
		[
			"M-4 10 Q-24 33 -52 48",
			"M-2 11 Q-15 32 -37 50",
			"M-1 12 Q-8 32 -19 51",
			"M1 12 Q0 31 -3 51",
			"M3 12 Q7 33 13 50",
			"M5 12 Q15 31 29 47",
			"M7 12 Q25 31 46 44"
		].forEach((d) => stroke(c, d, "#bc975e", .9));
		stroke(c, "M-23 22 Q-7 26 10 23 M-35 31 Q-1 38 27 31 M-47 41 Q-13 48 30 41", "#f3dba5", 1.15);
		stroke(c, "M-63 50 C-27 58 27 51 63 42", "#fae7aa", 2.2);
		shape(c, "M-16 16 Q-9 8 -6 7 Q0 2 7 8 L15 16 Q3 20 -16 16 Z", wash(c, -8, 7, 10, 18, "#718d81", "#3b6662"), "#695a40", 1.2);
		stroke(c, "M-12 15 Q1 18 12 15", paleGold, 1.2);
		c.restore();
	}
	function foldedLeg(c, cloth, side, robe, fisher) {
		c.save();
		c.scale(side, 1);
		shape(c, "M-12 33 Q-28 29 -42 35 C-54 39 -61 49 -55 58 Q-52 66 -37 68 C-21 70 4 61 19 53 L14 44 Q-6 49 -24 48 Q-14 43 -12 33 Z", wash(c, -39, 33, -28, 67, cloth.light, cloth.base, cloth.shade), ink, 1.55);
		stroke(c, "M-48 40 Q-39 35 -30 38 M-48 49 Q-44 53 -29 53 Q-14 53 -4 50", cloth.soft, 1.65);
		stroke(c, "M-52 57 Q-47 63 -35 63 Q-17 62 5 55", robe ? gold : cloth.dark, 1.35);
		if (robe) cloud(c, -39, 58, .48, cloth.light);
		const shoe = fisher ? "#927451" : "#43545b";
		const binding = fisher ? "#edd29b" : "#acc0ae";
		shape(c, "M7 47 Q12 46 16 43 Q20 41 22 37 Q23 34 25 36 Q29 42 25 48 Q21 53 12 56 L6 52 Z", wash(c, 12, 42, 22, 53, binding, shoe), ink, 1.15);
		stroke(c, "M11 47 L16 52 M15 45 L20 50 M18 44 Q22 43 24 39", binding, 1);
		c.restore();
	}
	function restingSleeve(c, color, side, robe, fisher) {
		c.save();
		c.scale(side, 1);
		shape(c, robe ? "M-17 0 Q-26 -1 -29 8 L-37 24 Q-41 32 -35 39 Q-28 46 -16 42 L-7 34 L-14 24 Q-21 25 -23 25 L-16 14 Z" : "M-17 1 Q-26 -1 -29 8 L-33 22 Q-36 29 -30 33 L-17 38 L-9 29 L-22 23 L-16 13 Z", wash(c, -28, 2, -18, 41, robe || fisher ? color.light : "#fff0d4", robe || fisher ? color.base : "#e6dfc9", robe || fisher ? color.shade : "#b9c5b8"), ink, 1.3);
		stroke(c, "M-27 15 Q-29 24 -27 28 Q-24 30 -21 30", color.soft, 1.2);
		shape(c, robe ? "M-18 27 Q-15 24 -12 24 L-3 34 Q-8 38 -13 39 Z" : "M-18 29 L-13 25 L-7 29 L-13 37 L-18 36 Z", robe ? "#eadfc0" : color.shade, color.dark, 1);
		stroke(c, robe ? "M-15 27 L-7 35" : "M-15 29 L-12 32", robe ? gold : color.light, 1.2);
		c.restore();
	}
	function drawMeditatingBody(c, look, dye, drawHead) {
		const fisher = look.hat && look.basket;
		const bamboo = look.outfit === "bamboo-traveler";
		const robe = look.robe && !fisher && !bamboo;
		const cloth = silk(dye ?? (bamboo ? "#566c49" : fisher ? "#337971" : void 0), look.robe);
		const skin = illustratedSkinTones[look.face?.skin ?? "wheat"];
		c.save();
		c.lineCap = "round";
		c.lineJoin = "round";
		c.translate(128, 158);
		oval(c, 0, 68, 49, 4.4, "rgba(37,52,48,.18)");
		if (look.basket) {
			c.save();
			c.translate(45, 35);
			c.rotate(.14);
			basket(c, false, 0);
			c.restore();
		}
		shape(c, "M-22 31 Q-45 39 -50 54 Q-56 66 -40 68 Q-18 74 -2 69 Q19 75 41 68 Q52 64 49 51 Q38 39 21 31 Z", wash(c, 0, 33, 0, 71, cloth.base, cloth.dark), ink, 1.4);
		if (bamboo) bambooCoat(c, cloth, false, 0, 0, true);
		else if (fisher) fisherTunic(c, cloth, false, 0, 0);
		else {
			jacket(c, cloth, false, 0, robe);
			belt(c, cloth, false, 0, 0);
		}
		foldedLeg(c, cloth, 1, robe, fisher);
		c.save();
		c.translate(0, 3);
		foldedLeg(c, cloth, -1, robe, fisher);
		c.restore();
		if (fisher) {
			c.save();
			c.scale(1, .7);
			rushCape(c, false, 0, 0);
			c.restore();
		}
		restingSleeve(c, cloth, 1, robe, fisher);
		restingSleeve(c, cloth, -1, robe, fisher);
		if (bamboo) {
			c.save();
			c.scale(1, .71);
			bambooMantle(c, cloth, false, 0, 0);
			c.restore();
		}
		const hands = wash(c, -5, 23, 3, 41, skin.light, skin.base);
		shape(c, "M-11 30 Q-8 28 -6 30 L0 33 Q5 33 10 32 Q13 34 9 37 Q5 40 -2 40 Q-7 40 -13 35 Z", hands, skin.line, 1.1);
		shape(c, "M11 30 Q6 32 3 31 Q0 30 -3 32 Q-5 34 -1 35 L3 35 Q-3 37 -8 35 Q-10 35 -10 37 Q-5 41 3 39 Q9 38 14 34 Z", hands, skin.line, 1.05);
		stroke(c, "M-4 35 Q0 37 4 35", skin.shadow, .8);
		c.translate(-128, -134);
		drawHead();
		if (look.hat) hat(c, 0, false);
		c.restore();
	}
	function drawIllustratedBody(c, look, dye, direction, phase, drawHead) {
		const yaw = facing[direction] * Math.PI / 4;
		const lateral = Math.sin(yaw), depth = Math.cos(yaw);
		const profile = Math.abs(lateral), rear = depth < -.1;
		const swing = phase === null ? 0 : Math.sin(phase);
		const bob = phase === null ? 0 : -2.6 * Math.sin(phase) ** 2;
		const fisher = look.hat && look.basket;
		const bamboo = look.outfit === "bamboo-traveler";
		const longRobe = look.robe && !fisher && !bamboo;
		const cloth = silk(dye ?? (bamboo ? "#566c49" : fisher ? "#337971" : void 0), look.robe);
		const skin = illustratedSkinTones[look.face?.skin ?? "wheat"];
		c.save();
		c.lineJoin = "round";
		c.lineCap = "round";
		const sides = lateral < 0 ? [1, -1] : [-1, 1];
		const far = sides[1], near = sides[0];
		function drawArm(side) {
			const nearSide = side === near;
			const across = side * 18 * depth + (nearSide ? -1 : 1) * 5 * lateral;
			const handSide = Math.abs(across) > 7 ? Math.sign(across) : nearSide ? -Math.sign(lateral) : Math.sign(lateral);
			c.save();
			c.translate(128 + across + lateral * swing * -side * 3, 141 + bob + (nearSide ? 1.7 : -1));
			c.rotate(swing * side * (lateral * .23 + .035));
			if (profile > .9 && !nearSide) {
				c.translate(4 * lateral, 0);
				c.scale(.78, 1);
			}
			sleeve(c, cloth, longRobe, handSide, skin, fisher);
			c.restore();
		}
		function drawCreel() {
			c.save();
			c.translate(128 + 29 * depth - 24 * lateral, 177 + bob);
			c.rotate(-.12 * depth + swing * .035);
			basket(c, rear, profile);
			c.restore();
		}
		const shadow = c.createRadialGradient(128, 241, 1, 128, 241, 24);
		shadow.addColorStop(0, "rgba(45,58,49,.19)");
		shadow.addColorStop(1, "rgba(45,58,49,0)");
		c.save();
		c.translate(0, 183.16);
		c.scale(1, .24);
		oval(c, 128, 241, 24, 23, shadow);
		c.restore();
		for (const side of [far, near]) {
			const step = side * swing;
			c.save();
			c.translate(128 + side * 12 * depth + lateral * (side === near ? -3 : 3) + step * 14 * lateral, 240 + (side === near ? 1 : -1) + step * 3 * depth - Math.max(0, step) * 7);
			c.rotate(-lateral * step * .2);
			if (bamboo) bambooBoot(c, cloth, rear, profile, Math.sign(lateral));
			else if (fisher) fisherLeg(c, cloth, profile, Math.sign(lateral));
			else boot(c, rear, profile, Math.sign(lateral), cloth);
			c.restore();
		}
		if (longRobe) {
			const trail = Math.abs(lateral) > .5 ? -Math.sign(lateral) : Math.sign(depth);
			c.save();
			c.translate(128 + trail * 13, 170 + bob);
			c.scale(trail, 1);
			sashEnds(c, cloth, swing * trail);
			c.restore();
		}
		if (look.basket && !rear && !fisher) drawCreel();
		drawArm(far);
		c.save();
		c.translate(128, 134 + bob);
		c.scale(1 - .33 * profile, 1);
		if (!fisher && !bamboo) skirt(c, cloth, rear, look.robe, swing);
		shape(c, "M-7 -13 Q0 -16 7 -13 L7 1 Q6 8 0 12 Q-6 9 -8 1 Z", wash(c, -4, -12, 3, 5, skin.shadow, skin.base), skin.line, 1.1);
		if (bamboo) bambooCoat(c, cloth, rear, lateral, swing);
		else if (fisher) fisherTunic(c, cloth, rear, lateral, swing);
		else {
			jacket(c, cloth, rear, lateral, look.robe);
			belt(c, cloth, rear, lateral, swing);
		}
		c.restore();
		if (fisher) {
			c.save();
			c.translate(128, 134 + bob);
			rushCape(c, rear, lateral, swing);
			c.restore();
		}
		if (look.basket) {
			c.save();
			c.translate(128, 134 + bob);
			c.scale(1 - .33 * profile, 1);
			c.save();
			c.scale(depth < 0 ? -1 : 1, 1);
			stroke(c, "M-13 -3 C-12 10 6 28 18 36", "#5e5945", 3);
			stroke(c, "M-13 -3 C-12 10 6 28 18 36", "#ddbe86", 1.5);
			c.restore();
			c.restore();
		}
		if (look.basket && (fisher || rear)) drawCreel();
		drawArm(near);
		if (bamboo) {
			c.save();
			c.translate(128, 134 + bob);
			bambooMantle(c, cloth, rear, lateral, swing);
			c.restore();
		}
		c.save();
		c.translate(lateral * swing * .55, bob);
		drawHead();
		if (look.hat) hat(c, yaw, rear);
		c.restore();
		c.restore();
	}
	//#endregion
	//#region src/components/cultivation/paperDoll.ts
	const defaultCultivationFace = {
		shape: "oval",
		skin: "wheat",
		hair: "knot",
		eyes: "calm"
	};
	function wornOutfit(look, equipped) {
		if ((look.outfit ?? equipped) === "bamboo-traveler") return "bamboo-traveler";
		if (look.hat || look.basket) return "fisher";
		return look.robe ? "robe" : "training";
	}
	function wearOutfit(look, outfit) {
		const fisher = outfit === "fisher";
		const { outfit: previous, ...layers } = look;
		const named = outfit === "bamboo-traveler" ? { outfit } : previous !== void 0 ? { outfit: "" } : {};
		return {
			...layers,
			...named,
			robe: outfit !== "training",
			hat: fisher,
			basket: fisher
		};
	}
	function paintAvatar(canvas, look, dye, direction, size, walking, pixelRatio, pose = "standing") {
		const face = look.face ?? defaultCultivationFace;
		const portrait = size === "portrait" || size === "swatch";
		const frames = walking && !portrait && pose === "standing" ? 13 : 1;
		const logicalSize = {
			large: 304,
			portrait: 112,
			swatch: 56,
			small: 64,
			map: 108
		}[size];
		const pixels = Math.min(frames > 1 ? 304 : 512, Math.round(logicalSize * Math.max(1, Math.min(2, pixelRatio))));
		canvas.width = pixels * frames;
		canvas.height = pixels;
		const ctx = canvas.getContext("2d");
		if (!ctx) throw new Error("无法绘制角色");
		for (let i = 0; i < frames; i++) {
			ctx.save();
			try {
				ctx.translate(i * pixels, 0);
				ctx.beginPath();
				ctx.rect(0, 0, pixels, pixels);
				ctx.clip();
				if (portrait) {
					ctx.scale(pixels / 153, pixels / 153);
					ctx.translate(-51.5, -5);
					drawIllustratedHead(ctx, face, "s", false);
				} else {
					ctx.scale(pixels / 256, pixels / 256);
					if (pose === "meditate") drawMeditatingBody(ctx, look, dye, () => drawIllustratedHead(ctx, face, "s", look.hat, true));
					else drawIllustratedBody(ctx, look, dye, direction, i === 0 ? null : (i - 1) * Math.PI * 2 / 12, () => drawIllustratedHead(ctx, face, direction, look.hat));
				}
			} finally {
				ctx.restore();
			}
		}
	}
	//#endregion
	//#region src/components/cultivation/itemArt.ts
	const relicNames = new Map([
		["wood-seal", "青木印"],
		["tide-seal", "归潮印"],
		["mist-bell", "听澜铃"],
		["mountain-bell", "镇岳钟"],
		["scarlet-fist", "赤煞拳印"],
		["water-mirror", "照水灵镜"],
		["ember-banner", "烬魂幡"]
	]);
	function relicArt(id) {
		const name = id && relicNames.get(id);
		return name ? {
			name,
			src: "/images/cultivation/gear-" + id + ".webp"
		} : void 0;
	}
	//#endregion
	exports.paintAvatar = paintAvatar;
	exports.relicArt = relicArt;
	exports.wearOutfit = wearOutfit;
	exports.wornOutfit = wornOutfit;
	return exports;
})({});
