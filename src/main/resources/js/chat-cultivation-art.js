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
	function sideLocks(c, hair, p, turn, hat) {
		const sheen = wash$1(c, -33, -22, 26, 57, p.light, p.mid, p.dark);
		if (hair === "twin") for (const side of [-1, 1]) {
			c.save();
			c.translate(side * ((hat ? 43 : 48) - turn * 6) - turn * 7, (hat ? -17 : -24) + side * turn * 5);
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
			if (hat) {
				c.translate(-turn * 8 - 2, 6);
				c.scale(.88, .82);
			} else {
				c.translate(-turn * 15 - 2, -5);
				c.scale(1.06, 1.3);
			}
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
		oval: "M-42 -12C-44 6 -40 24 -30 35C-22 43 -10 50 0 50C11 50 23 42 31 34C40 24 44 6 40 -12Z",
		square: "M-43 -12C-45 4 -43 24 -38 33C-35 38 -28 41 -21 44Q-11 48 -3 48Q5 48.6 12 46.5C25 43 34 38 38 31Q45 16 41 -13Z",
		round: "M-43 -12C-49 5 -47 21 -40 31C-32 41 -18 47 -2 47C14 47.8 32 42 40 32Q49 20 43 -12Z",
		heart: "M-44 -12C-48 4 -44 21 -34 30C-25 37 -15 42 -8 47Q-2 51.2 1.5 51Q6 50.5 12 45.7C23 38 35 31 40 22Q45 11 40 -13Z"
	};
	const profileCheek = "C39.6 36 38.4 35.1 39.5 34.1C40.5 33 41.5 32.3 40.8 31.2Q40.5 30.1 39.6 29.4Q41.6 27.7 41.1 24.9C44.7 24.7 46.1 23.5 44.9 21.5C43.2 19.5 41.6 17.8 41.4 15.2Q43.6 3.8 39 -13Z";
	const profileJaws = {
		oval: "M-34 -22C-42 6 -23 34 -3 42Q10 49 21 48.5C29 48.2 34 44.2 37.3 39.8Q39 37.9 39.6 36.2" + profileCheek,
		square: "M-34 -22C-41 8 -27 31 -15 38Q5 49 20 47.8Q30 47.4 36.8 41.7Q39 39.2 39.6 36.2" + profileCheek,
		round: "M-35 -22C-44 5 -35 29 -17 39C-3 47 13 49 24 46.6Q34.5 44.8 38.1 39.3Q39 38.4 39.6 36.2" + profileCheek,
		heart: "M-34 -22C-41 5 -27 28 -13 36C-3 41 12 50.5 21 49.7Q29 49.1 36.7 40.3Q39 38.4 39.6 36.2" + profileCheek
	};
	function ear(c, x, y, scaleX, p) {
		c.save();
		c.translate(x, y);
		c.scale(scaleX, 1);
		shape$1(c, "M5 -6C-1 -15 -14 -11 -12 -1C-11 7 -3 12 4 9Q8 7 7 3Z", wash$1(c, -8, -9, 2, 11, p.light, p.base, p.shadow), p.line, 1.3);
		shape$1(c, "M-8 -3C-7 -9 0 -8 2 -2Q-4 -4 -4 1Q-4 5 -1 6Q-6 6 -7 1Q-3 -3 -8 -3Z", p.shadow);
		shape$1(c, "M-9 -4Q-6 -10 -2 -7", void 0, p.light, 1);
		c.restore();
	}
	function blush(c, x, y, width, color, angle = 0) {
		c.save();
		c.translate(x, y);
		c.rotate(angle);
		c.scale(width, Math.min(7.8, width * .6));
		const tint = c.createRadialGradient(0, 0, 0, 0, 0, 1);
		tint.addColorStop(0, color + "63");
		tint.addColorStop(.5, color + "37");
		tint.addColorStop(1, color + "00");
		oval$1(c, 0, 0, 1, 1, tint);
		c.restore();
	}
	const eyes = {
		calm: {
			top: "M-11.2 .9C-8.6 -3.9 -3.6 -6.3 2 -5.6Q7.8 -5 10.9 .6",
			bottom: "Q8.1 5 2.8 5.9Q-5.7 7.1 -11.2 .9Z",
			ink: "Q6.8 -3.9 2.2 -4.2C-3.3 -4.8 -7.2 -2.6 -10 1.3Q-11 2.3 -12.1 .2Z"
		},
		keen: {
			top: "M-12.4 -3.1Q-7.5 -5.9 -2.4 -5.2C2.7 -4.6 7.3 -2.7 11.3 1.7",
			bottom: "Q6.7 5.1 .5 4.9Q-7.6 4.8 -12.4 -3.1Z",
			ink: "Q5.1 -2.9 -2.5 -3.8Q-7.5 -4.6 -11.4 -2Q-12.1 -1.9 -13 -3.5Z"
		},
		apricot: {
			top: "M-11.8 1C-9.1 -5.1 -3.7 -7.8 1.8 -7.3Q8.3 -7 10.8 .8",
			bottom: "Q8.1 7.4 2.5 8Q-5.5 9.4 -11.8 1Z",
			ink: "Q8 -5.6 2.2 -5.8C-3.5 -6.6 -7.4 -3.5 -10.5 1.8Q-11.7 2.1 -12.7 .6Z"
		},
		peach: {
			top: "M-14 -3.6C-12.1 -2.9 -10.6 -3.6 -8 -4.6C-1.9 -6.9 5.1 -4.8 10.9 1.6",
			bottom: "Q7.3 5.5 1.5 5.7C-5.3 5.8 -9.5 2.7 -14 -3.6Z",
			ink: "Q5 -3.2 .3 -3.6C-5.2 -4.6 -8.6 -1.4 -11 -1.8Q-13.1 -1.9 -14 -3.6Z"
		}
	};
	function eye(c, face, x, y, sx, sy, gaze, lightSide, closed) {
		const skin = illustratedSkinTones[face.skin];
		c.save();
		c.translate(x, y);
		c.scale(sx, sy);
		const lash = wash$1(c, -11, -2, 10, 1, "#564242", "#3f3538", "#8d675b");
		if (closed || face.eyes === "smile") {
			shape$1(c, closed ? "M-11 -.8C-7 2.7 -3.5 4.3 1 4Q6 3.8 10.8 .7Q6.2 5.4 .9 5.6Q-6.2 5.7 -11 -.8Z" : "M-11.7 1.2C-8.4 -2.9 -4.8 -5.3 -.8 -5.2Q6.3 -5 10.2 .4Q4.8 -3.6 -.7 -3.6Q-5 -3.6 -10 .8Z", lash);
			shape$1(c, closed ? "M-7.9 4.9Q-5 6.4 -2.6 6.4" : "M-8.7 4Q-6.5 5.7 -4.3 5.8", void 0, skin.line + "86", .75);
			c.restore();
			return;
		}
		const contour = eyes[face.eyes];
		const opening = contour.top + contour.bottom;
		shape$1(c, opening, wash$1(c, 0, -7, 0, 7, "#d4c4b9", "#fff4e1", "#fff9ec"), wash$1(c, -12, 0, 11, 0, skin.line + "bd", skin.line + "74", skin.base), .85);
		c.save();
		c.clip(paths$1.get(opening));
		const [rim, hue, glow] = irisPaint(face.eyes, face.irisColor);
		c.translate(gaze + .9, -.55);
		const radius = face.eyes === "apricot" ? 6.8 : 6.45;
		oval$1(c, 0, 0, radius, radius * 1.14, rim);
		const iris = c.createLinearGradient(0, -7, 0, 7);
		iris.addColorStop(0, rim);
		iris.addColorStop(.37, rim);
		iris.addColorStop(.62, hue);
		iris.addColorStop(1, glow);
		oval$1(c, 0, 0, radius - .65, radius * 1.14 - .7, iris);
		oval$1(c, lightSide * .15, -.6, 3.05, 3.28, wash$1(c, 0, -3.8, .4, 3.5, "#342c31", rim, rim));
		shape$1(c, "M-4.2 3.4Q-1.1 6.1 3.5 3.9Q1.4 6.9 -1.3 5.8Q-3.6 5.2 -4.2 3.4Z", glow + "d2");
		oval$1(c, lightSide * 2.2, -2.35, 1.75, 1.38, "#fff9e9", lightSide * .27);
		oval$1(c, -lightSide * 3.2, 3.05, .83, .6, glow);
		c.restore();
		shape$1(c, contour.top + contour.ink, lash);
		shape$1(c, face.eyes === "apricot" ? "M-8.8 -5.8Q-4.1 -10 .1 -9.4" : "M-9 -5.9Q-5.6 -8 -2.3 -7.7", void 0, wash$1(c, -10, -6, 1, -8, skin.line + "24", skin.line + "90", skin.line + "12"), .74);
		c.restore();
	}
	const brows = {
		calm: "M-10.8 .5C-7.1 -2.7 -1.4 -3.4 4.5 -2.1Q8.5 -1.4 9 -.4Q8.8 .3 7.4 .2C1.3 -1.2 -5 -2.4 -10.8 .5Z",
		keen: "M-11.6 -2.3Q-5.7 -4.5 -.8 -3Q6 -.6 9.7 .4Q10.4 1.3 8.5 1.8Q4.3 1.2 -1.6 -1Q-6.3 -2.8 -11.6 -2.3Z",
		apricot: "M-10.6 .5C-6.8 -3.7 -2 -5.1 3.4 -3.8Q7.3 -2.8 8.3 -1.8Q7.9 -.9 6.2 -1.5C-.6 -3.9 -5.2 -3.3 -10.6 .5Z",
		smile: "M-10.7 -.3Q-5.1 -6 .4 -5Q6.6 -4.4 8.4 -2.1Q7.9 -1.4 6.3 -2.2Q-1.3 -6 -10.7 -.3Z",
		peach: "M-10.6 .3C-7.9 -3.5 -2.5 -4.2 2.5 -3.3Q6.4 -2.7 9 -1.7Q9.6 -.8 7.8 -.6C1.2 -2 -4.6 -3.5 -10.6 .3Z"
	};
	function brow(c, face, x, y, sx, p) {
		c.save();
		c.translate(x, y);
		c.scale(sx, 1.12);
		shape$1(c, brows[face.eyes], wash$1(c, -10, -2, 9, -1, p.mid + "99", p.line + "e4", p.mid + "cf"));
		c.restore();
	}
	const lips = {
		calm: {
			seam: "M-5 .1Q-2.8 -.15 -.2 .25Q2.8 .65 5.2 -.35",
			lower: "M-3.5 .4Q-.5 3.1 2.8 1.6L4.3 .2Q.2 1.1 -3.5 .4Z"
		},
		keen: {
			seam: "M-4.8 .4Q-1.7 -.65 .3 -.35Q2.8 -.05 4.8 -.3",
			lower: "M-3.3 .35Q-.4 2.3 2.6 1.5L3.8 .2Q-.1 .1 -3.3 .35Z"
		},
		apricot: {
			seam: "M-4.1 .1Q-1 -1 .2 -.6Q2.6 -.1 4.4 .4",
			lower: "M-4.1 .2Q-1.8 3.8 .7 3.4Q3.1 3.1 4.4 .4Q-.4 -.1 -4.1 .2Z"
		},
		peach: {
			seam: "M-5.7 -.4C-3 .3 -1.4 1.1 .4 .9Q3.1 .8 5.7 -.9",
			lower: "M-4.8 .15Q-1.5 3.4 1.1 2.6Q3.1 2.3 4.4 .3Q.7 1.8 -4.8 .15Z"
		},
		smile: {
			seam: "M-6.5 -1Q-1.5 .8 1 .4Q4.1 .2 6.2 -1",
			lower: "M-6.5 -1Q-4.2 4.9 .1 5.2Q3.7 5.5 6.2 -1Q.2 1.5 -6.5 -1Z"
		}
	};
	function mouth(c, face, x, y, sx, closed, skin) {
		c.save();
		c.translate(x, y);
		c.scale(sx, 1);
		const expression = closed ? "calm" : face.eyes;
		const lip = lips[expression];
		shape$1(c, lip.lower, expression === "smile" ? "#bd7a72" : skin.blush + "a6");
		shape$1(c, lip.seam, void 0, wash$1(c, -6, 0, 6, 0, skin.line + "ae", "#925c56", skin.line + "aa"), 1.05);
		if (expression === "smile") shape$1(c, "M-2.3 3.4Q1.5 1.6 3.5 2.2Q.7 5.7 -2.3 3.4Z", "#e4a196");
		c.restore();
	}
	function faceArt(c, face, turn, profile, lightSide, eyesClosed, hair) {
		const skin = illustratedSkinTones[face.skin];
		c.save();
		c.translate(turn * 4, 0);
		const jaw = profile ? profileJaws[face.shape] : jaws[face.shape];
		c.save();
		if (!profile) c.transform(1, 0, turn * .26, 1, 0, 0);
		const light = c.createRadialGradient(-8 + turn * 21, 14, 6, -6 + turn * 20, 14, 63);
		light.addColorStop(0, skin.light);
		light.addColorStop(.58, skin.base);
		light.addColorStop(1, skin.shadow);
		shape$1(c, jaw, light, skin.line, 1.45);
		c.clip(paths$1.get(jaw));
		shape$1(c, profile ? "M-30 24Q-14 44 18 46Q31 47 38 39Q28 55 13 52Q-16 50 -30 30Z" : "M-42 22C-33 38 -12 49 1 47Q21 46 36 31Q20 52 1 53Q-27 50 -42 31Z", skin.shadow + "55");
		if (!profile) c.transform(1, 0, -turn * .26, 1, 0, 0);
		c.translate(-turn * 6, 3);
		shape$1(c, profile ? sideFringe : fringes[face.hair], skin.shadow + "79");
		c.restore();
		if (profile) {
			blush(c, 21, 26, 15, skin.blush, -.15);
			eye(c, face, 28, 13.2, .7, .98, 1.7, lightSide, eyesClosed);
			brow(c, face, 28, 1.5, .73, hair);
			shape$1(c, "M42.5 23.7Q40.9 24.5 39.9 23.8", void 0, skin.line + "9f", .9);
			mouth(c, face, 37.9, 31.6, .53, eyesClosed, skin);
		} else {
			const near = -17.8 + turn * 14, far = 17.8 + turn * 17;
			const farWidth = 1 - turn * .56;
			const gaze = turn * 2.8;
			blush(c, near - 7.5, 24.8, 16, skin.blush, .16);
			blush(c, far + 6, 24.6 - turn * 2, 15 - turn * 6, skin.blush, -.16);
			eye(c, face, near, 13.2, 1.04, 1.14, gaze, lightSide, eyesClosed);
			eye(c, face, far, 13.2 - turn * 2.8, -1.04 * farWidth, 1.14 - turn * .24, -gaze, -lightSide, eyesClosed);
			brow(c, face, near, 1.3, 1, hair);
			brow(c, face, far, 1.3 - turn * 1.8, -farWidth, hair);
			c.save();
			c.translate(turn * 26, 0);
			shape$1(c, "M1.2 19Q1.7 21.3 3.5 22.8Q3.9 24.3 1.5 25.1Q-.3 25.5 -2.1 24.5Q1.1 24.2 1.6 22.9Z", skin.shadow + "8b");
			shape$1(c, "M-1.8 22.6Q-.9 22.2 .1 22.3", void 0, skin.light, .98);
			c.restore();
			mouth(c, face, turn * 16.3, 33.1, 1 - turn * .16, eyesClosed, skin);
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
		c.save();
		if (!rear) c.scale(1, .77);
		shape$1(c, hair === "short" ? "M-48 -6C-59 6 -46 23 -48 32L-41 28Q-42 38 -30 44L-31 37Q-22 47 -14 47L-14 43Q-5 53 2 49Q14 47 20 40L19 46Q29 43 36 34L36 39Q50 33 48 23Q56 20 52 4Q58 -10 44 -23Z" : "M-48 -9C-56 1 -51 22 -43 28Q-44 36 -38 41Q-35 34 -32 35Q-24 45 -12 47Q-13 42 -11 40Q-1 50 10 47Q9 43 11 40Q25 46 34 37Q32 35 35 30Q39 34 41 37Q49 28 48 21Q55 13 52 -4Q50 -20 39 -24Z", wash$1(c, -42, -9, 30, 49, p.mid, p.dark, p.line), p.line, 1.85);
		if (rear) {
			shape$1(c, "M-43 -13Q-50 2 -40 21Q-34 33 -35 37Q-37 30 -41 27Q-53 11 -46 -9ZM-12 12Q-16 30 -6 41Q-9 35 -7 28Z", p.mid);
			shape$1(c, "M-40 6Q-40 18 -32 25M33 13Q31 27 23 33M-27 28Q-21 35 -17 37", void 0, p.light, 1.1);
		}
		c.restore();
	}
	const sideFringe = "M-48 26C-56 14 -56 -2 -52 -19C-46 -44 -27 -55 -6 -54C19 -63 43 -49 49 -33Q58 -22 54 -11Q51 -4 47 -2Q48 -9 42 -14Q40 -8 38 -6Q39 -15 33 -23Q36 -9 27 -4Q27 -10 22 -13Q19 -3 11 1Q13 -4 12 -7Q7 -2 3 6Q-4 20 -12 26Q-11 20 -12 16Q-15 26 -24 31L-23 25Q-28 34 -36 38Q-35 34 -37 29Q-43 32 -46 30L-44 23Z";
	const hairHighlights = {
		knot: "M-44 -22C-34 -48 -10 -52 -1 -46C-12 -47 -31 -38 -39 -25L-36 -33Q-41 -28 -44 -22ZM6 -45Q32 -44 41 -21Q28 -37 12 -39Q20 -35 21 -30Q16 -39 6 -45Z",
		short: "M-47 -22Q-36 -46 -14 -46L-20 -41Q-31 -38 -38 -29L-36 -36ZM-8 -43Q4 -51 14 -46L8 -42L9 -38Q1 -41 -7 -35ZM19 -42Q38 -39 44 -22Q34 -32 26 -32L27 -35Z",
		silver: "M-47 -18C-41 -42 -20 -52 -3 -47C-20 -47 -29 -38 -37 -26Q-34 -35 -29 -38Q-41 -30 -47 -18ZM2 -46C20 -52 42 -32 43 -22Q30 -38 13 -40Q23 -35 25 -28Q17 -40 2 -46Z",
		twin: "M-43 -24Q-31 -47 -9 -46Q-24 -42 -34 -28Q-33 -33 -31 -36Q-40 -28 -43 -24ZM-2 -45Q9 -48 19 -43Q9 -42 7 -37Q5 -42 -2 -45ZM25 -41Q35 -38 41 -25L34 -31L35 -28Z",
		braid: "M-43 -24C-33 -47 -6 -50 6 -44Q-16 -44 -33 -27Q-30 -34 -27 -36ZM13 -44Q37 -41 43 -21Q28 -38 14 -38L20 -36Z",
		pony: "M-41 -29Q-28 -49 -7 -47Q-19 -42 -24 -36Q-24 -39 -21 -41Q-34 -36 -41 -29ZM-1 -45Q15 -50 28 -39Q14 -44 8 -38Q5 -43 -1 -45ZM30 -38Q40 -33 44 -21L38 -29Z",
		wave: "M-45 -23C-40 -37 -26 -48 -14 -46Q-27 -41 -30 -32Q-30 -36 -28 -38Q-39 -31 -45 -23ZM-5 -44Q5 -51 20 -45Q9 -46 7 -40L6 -42L3 -40ZM24 -41Q41 -35 44 -22Q37 -31 28 -33L30 -34Z"
	};
	const fringeLocks = {
		knot: "M14 -44C4 -37 -3 -15 -27 -3Q-6 -15 -3 -29Q-12 -13 -37 1C-17 -16 -11 -39 14 -44ZM23 -39Q35 -27 37 -10L43 0Q31 -9 30 -21Q29 -32 23 -39Z",
		short: "M-3 -45Q-7 -29 -24 -19L-17 -21Q-26 -10 -40 -6Q-32 -10 -32 -14L-41 -10C-26 -22 -21 -37 -3 -45ZM21 -42Q33 -35 35 -24L40 -19L34 -21L38 -13Q26 -23 21 -42Z",
		silver: "M9 -47C5 -36 -4 -22 -26 -9C-36 -2 -42 8 -43 16C-46 2 -37 -12 -27 -19Q-4 -33 9 -47ZM20 -43Q21 -31 34 -18C41 -11 47 -2 44 8Q45 -5 32 -15Q18 -28 20 -43Z",
		twin: "M3 -46Q-3 -25 -22 -14L-16 -16Q-24 -7 -37 -5C-23 -14 -15 -21 -13 -29Q-9 -42 3 -46ZM8 -44Q14 -30 23 -26Q28 -23 34 -17Q20 -20 15 -29Q11 -35 8 -44Z",
		braid: "M16 -45C11 -35 -1 -23 -22 -17Q-29 -15 -37 -8Q-33 -17 -25 -21C-6 -28 6 -37 16 -45ZM24 -38Q29 -27 40 -19Q47 -13 48 -3Q44 -12 37 -15Q23 -25 24 -38Z",
		pony: "M14 -45Q-1 -34 -3 -22C-9 -11 -29 -4 -37 6Q-35 -4 -23 -11Q-9 -20 -8 -29Q-12 -21 -16 -19Q-7 -37 14 -45ZM24 -41Q32 -32 35 -22Q39 -14 45 -10C33 -14 29 -26 24 -41Z",
		wave: "M9 -46C0 -41 -7 -29 -24 -25C-32 -23 -35 -14 -34 -9Q-31 -18 -23 -19C-2 -23 -3 -38 9 -46ZM21 -41Q20 -33 32 -27C43 -21 47 -12 43 -5Q44 -16 31 -21Q18 -27 21 -41Z"
	};
	const fringeSilk = {
		knot: "M11 -44C-7 -37 -9 -18 -28 -8C-10 -20 -8 -38 11 -44ZM22 -39Q30 -32 32 -22Q29 -31 22 -39Z",
		short: "M3 -44Q-7 -38 -14 -26Q-17 -22 -21 -19Q-15 -23 -11 -31Q-5 -40 3 -44ZM25 -35Q31 -32 34 -25Q30 -30 25 -35Z",
		silver: "M8 -46C-4 -33 -9 -23 -27 -13Q-37 -6 -39 1C-34 -13 -18 -18 -9 -30Q1 -43 8 -46ZM25 -37Q37 -21 42 -16Q35 -21 25 -37Z",
		twin: "M0 -44Q-7 -28 -18 -22Q-24 -18 -30 -12Q-25 -19 -18 -23Q-8 -29 0 -44ZM13 -40Q18 -32 23 -30Q17 -31 13 -40Z",
		braid: "M13 -45C1 -33 -6 -28 -22 -21Q-29 -18 -34 -13Q-30 -19 -23 -22C-9 -28 1 -34 13 -45ZM27 -35Q32 -29 39 -25Q32 -28 27 -35Z",
		pony: "M11 -44Q0 -36 -6 -25Q-12 -15 -25 -9Q-12 -17 -7 -26Q0 -38 11 -44ZM25 -37Q32 -30 34 -24Q30 -31 25 -37Z",
		wave: "M8 -46Q-7 -39 -13 -31C-22 -21 -31 -23 -37 -10C-32 -24 -23 -22 -14 -32Q-6 -41 8 -46ZM24 -38C24 -29 34 -28 38 -20Q34 -26 29 -28Q24 -31 24 -38Z"
	};
	const rearLocks = {
		knot: "M-8 -51C-36 -41 -47 -12 -38 15Q-41 -23 -12 -40Q-23 -28 -26 -16Q-17 -35 -4 -44ZM-30 29Q-9 35 7 12C4 28 -15 40 -25 35ZM11 -48Q40 -39 47 -6Q40 -31 16 -41Z",
		short: "M-10 -48Q-32 -43 -44 -15L-32 -27L-36 -15Q-26 -29 -17 -31ZM18 -43Q34 -36 43 -16L36 -21L41 -9Q31 -20 24 -33ZM-34 15Q-29 30 -17 34L-22 23L-17 26L-22 17ZM9 12Q10 27 1 36Q15 31 20 20L15 23L17 16Z",
		silver: "M-10 -50C-42 -41 -46 -3 -33 25C-39 0 -35 -28 -19 -39Q-32 -25 -31 -6Q-26 -36 -10 -50ZM9 -45C38 -32 33 8 28 25Q42 -4 33 -27Q26 -43 9 -45Z",
		twin: "M-2 -49C-4 -27 -17 -14 -42 -7Q-12 -7 -5 -29Q-8 -10 -23 1Q-1 -8 1 -32ZM7 -49Q12 -18 44 -9C24 -10 12 -18 7 -29Q13 -4 30 2C11 -3 3 -21 7 -49Z",
		braid: "M-8 -50C-40 -34 -44 -5 -36 14Q-40 -12 -18 -33Q-28 -16 -28 0Q-23 -29 -8 -50ZM-36 16Q-31 29 -5 37Q-23 25 -29 15Q-22 34 -2 40Q-25 38 -36 24ZM39 9Q35 29 4 40Q29 24 39 9Z",
		pony: "M-5 -47C-31 -43 -47 -27 -47 -11Q-37 -32 -15 -37Q-29 -29 -36 -15Q-21 -37 -5 -47ZM-34 17C-11 19 13 2 24 -28Q20 5 -11 18Q-23 24 -34 17ZM-22 33C2 29 15 18 24 4Q18 27 -5 35Z",
		wave: "M-9 -49C-38 -42 -42 -22 -34 -7Q-30 3 -38 20Q-25 6 -29 -7C-39 -27 -26 -39 -9 -49ZM12 -48C29 -39 38 -29 30 -12Q24 1 33 12Q40 22 32 33Q42 25 39 15C19 -10 50 -22 30 -39Z"
	};
	const templeLocks = {
		knot: "M-5 -13Q6 -11 6 2Q4 12 7 20Q1 17 0 12Q-2 18 -1 23Q-7 17 -6 10Q-3 -1 -5 -13Z",
		short: "M-6 -12Q4 -9 6 0L4 9L8 8Q7 14 2 17L1 12L-3 20Q-7 15 -5 7L-8 10Q-7 1 -6 -12Z",
		silver: "M-6 -14Q5 -10 5 2C7 13 -2 26 6 40Q-3 36 -5 26Q-7 32 -5 35C-14 22 -4 5 -6 -14Z",
		twin: "M-4 -12Q6 -8 5 3Q2 10 7 17Q4 17 1 13L2 20Q-7 16 -5 7Q-4 -1 -4 -12Z",
		braid: "M-5 -12Q3 -10 5 -1Q5 6 0 13Q-3 18 -1 21Q-8 18 -7 12Q-3 4 -5 -12Z",
		pony: "M-4 -13C5 -6 5 2 3 9Q-1 20 7 24Q-2 25 -4 16Q-6 21 -4 25C-10 19 -7 10 -5 4Q-3 -5 -4 -13Z",
		wave: "M-5 -13C7 -8 7 1 3 7C-4 16 -3 20 5 26Q10 31 5 38Q5 33 1 31C-11 25 -12 16 -7 8Q-2 0 -5 -13Z"
	};
	function temple(c, hair, p, x, scaleX) {
		c.save();
		c.translate(x, -3);
		c.scale(scaleX, 1);
		shape$1(c, templeLocks[hair], wash$1(c, 2, -12, -1, 33, p.mid + "00", p.dark, p.mid));
		shape$1(c, "M-4 -9Q1 -3 0 5Q-1 11 -3 14Q0 4 -2 0Z", p.light + "ac");
		c.restore();
	}
	function crown(c, hair, p, turn, back) {
		c.save();
		c.translate(-turn * 2, 0);
		const cap = c.createRadialGradient(-19, -30, 4, -12, -22, 70);
		cap.addColorStop(0, p.light);
		cap.addColorStop(.47, p.mid);
		cap.addColorStop(.82, p.dark);
		cap.addColorStop(1, p.line);
		const front = fringes[hair];
		const d = back ? turn ? "M-50 19Q-58 4 -53 -17C-48 -41 -27 -58 -4 -54C18 -61 42 -46 48 -29Q53 -19 51 -9Q51 -2 47 5Q47 -2 45 -4Q45 10 39 15L40 8Q37 24 31 29L32 22Q25 37 11 40L13 35Q0 44 -10 42Q-21 42 -31 32Q-30 36 -31 38Q-42 32 -46 20L-47 25Z" : "M-50 17Q-59 -4 -51 -22C-42 -49 -25 -56 -4 -54C18 -61 44 -46 51 -25Q60 -4 49 20Q48 8 47 8Q46 24 37 30Q40 23 34 26Q21 42 8 42L11 37Q-2 45 -10 42Q-22 41 -33 31Q-32 36 -31 38Q-42 33 -46 19L-46 25Z" : turn > .9 ? sideFringe : front;
		shape$1(c, d, cap, wash$1(c, 0, -39, 0, 23, p.line, p.line, p.dark), back ? 1.8 : 1.45);
		c.save();
		c.clip(paths$1.get(d));
		shape$1(c, back ? rearLocks[hair] : turn > .9 ? "M16 -46C2 -40 -8 -27 -17 -14Q-26 -4 -38 1Q-22 -10 -17 -22Q-8 -38 9 -44Q-6 -40 -20 -24Q-8 -42 16 -46ZM33 -38Q45 -32 48 -18Q42 -29 33 -32Z" : fringeLocks[hair], wash$1(c, -5, -48, -5, 35, p.mid + "55", p.dark + "be", p.line + "a8"));
		shape$1(c, hairHighlights[hair], wash$1(c, -36, -32, 29, -17, p.glint + "9c", p.light + "bd", p.mid + "22"));
		shape$1(c, "M-40 -30Q-33 -40 -22 -43Q-31 -38 -40 -30ZM-15 -45Q-11 -47 -7 -46L-13 -44Z", p.glint + "ce");
		if (back) {
			shape$1(c, "M-28 -37Q-39 -22 -39 -9Q-36 -23 -28 -31ZM21 -33Q32 -25 35 -16Q32 -22 29 -22Z", p.light + "ad");
			if (hair === "silver" || hair === "wave") shape$1(c, "M-1 -49C-15 -42 -24 -28 -24 -11Q-21 -31 -9 -40C-12 -35 -13 -30 -13 -27Q-9 -39 -1 -49ZM3 -46C17 -37 25 -18 22 0Q28 -24 12 -40Z", p.light + "bd");
		} else if (turn > .9) {
			shape$1(c, "M9 -46C-8 -31 -16 -8 -29 -1M16 -41Q8 -33 7 -22M-32 -27C-44 -13 -36 2 -42 14M26 -39Q40 -31 42 -18M-16 5Q-21 16 -27 18", void 0, p.dark, 1.2);
			shape$1(c, "M-15 -28Q-21 -15 -29 -10Q-22 -17 -20 -22ZM36 -32Q42 -27 45 -21Q41 -25 39 -25Z", p.light + "b8");
		} else shape$1(c, fringeSilk[hair], wash$1(c, -4, -45, -14, 2, p.glint + "a6", p.light + "a0", p.mid + "38"));
		c.restore();
		c.restore();
	}
	function flower(c, x, y) {
		c.save();
		c.translate(x, y);
		shape$1(c, "M-1 2Q-6 4 -8 1Q-4 0 -1 2ZM1 -1Q2 -6 6 -7Q6 -3 1 -1Z", "#92aa9a", "#667f74", .55);
		const petal = wash$1(c, -3, -6, 1, .8, "#fff3dd", "#eed5bd", "#d69b8c");
		for (let i = 0; i < 5; i++) {
			c.rotate(Math.PI * .4);
			shape$1(c, "M0 .1C-1.6 -.4 -4.1 -2.7 -3.2 -5.1Q-2.8 -6.2 -1.7 -5.7Q-.7 -7.4 .7 -6.2C2.9 -4.3 1.7 -1.7 0 .1Z", petal, "#ac8477", .42);
			shape$1(c, "M-.1 -1.1Q-1.4 -2.5 -1.8 -4.1", void 0, "#ce9986", .35);
		}
		oval$1(c, 0, 0, 1.35, 1.35, "#b88b53");
		oval$1(c, -.25, -.4, .63, .54, "#fff1c6");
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
		sideLocks(c, face.hair, p, turn, hat);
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
			faceArt(c, face, turn, profile, mirrored ? 1 : -1, eyesClosed, p);
			if (!profile) ear(c, -40 + turn * 7, 16, .85, illustratedSkinTones[face.skin]);
			crown(c, face.hair, p, turn, false);
			if (profile) ear(c, -8, 15, .74, illustratedSkinTones[face.skin]);
			else temple(c, face.hair, p, 43 + turn, -.82 + turn * .45);
			temple(c, face.hair, p, profile ? -5 : -41 + turn * 6, 1);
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
			c.translate(side * ((hat ? 44 : 49) - turn * 7) - turn * 8, (hat ? -10 : -17) + side * turn * 5);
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
	function trainingTrouser(c, hipX, hipY, ankleX, ankleY, near) {
		const dx = ankleX - hipX, dy = ankleY - hipY;
		c.save();
		c.translate(hipX, hipY);
		c.rotate(-Math.atan2(dx, dy));
		c.scale(near ? 1 : .91, Math.hypot(dx, dy) / 48);
		shape(c, "M-9 -3 C-15 8 -16 19 -12 29 Q-9 36 -7 43 Q-8 48 -4 49 Q2 51 6 47 L6 40 C8 32 13 24 12 11 Q12 2 8 -3 Z", wash(c, -14, 6, 11, 38, near ? "#a8b2a8" : "#8a978d", "#73827d", "#495e61"), ink, 1.2);
		shape(c, "M-10 8 C-14 21 -11 27 -7 33 Q-6 25 -7 21 Z", "#bcc3b2");
		stroke(c, "M7 15 Q8 25 3 34 M-6 41 Q0 44 6 40 M-5 45 Q0 47 4 44", "#536a68", 1.05);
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
			shape(c, "M-10 -9 C-27 -9 -30 4 -33 13 Q-36 26 -44 39 Q-32 36 -28 31 C-24 42 -13 51 -8 52 Q-6 49 -6 44 Q-2 51 6 58 C18 50 23 37 28 29 Q34 34 41 33 C33 22 34 7 27 0 Q20 -8 10 -10 Z", wash(c, -26, -2, 18, 41, cloth.soft, cloth.base, cloth.dark), ink, 1.45);
			shape(c, "M-18 -1 C-17 18 -23 25 -28 31 Q-25 41 -9 50 Q-14 35 -12 24 Q-10 9 -14 1 Z", cloth.shade);
			stroke(c, "M-39 35 Q-31 32 -27 27 Q-22 40 -10 47 M-4 42 Q0 49 6 53 Q20 43 27 25 L36 30", gold, 1.35);
			bambooSprig(c, 6, 36, 1.24, .39);
		} else {
			shape(c, "M-7 -9 Q-23 -10 -31 4 C-34 13 -33 23 -42 32 Q-32 32 -25 26 Q-24 32 -26 37 C-13 33 -8 20 2 11 L7 0 Z", wash(c, -30, -7, -12, 34, cloth.light, cloth.base, cloth.shade), ink, 1.35);
			shape(c, "M3 -10 Q18 -11 28 -3 C33 3 32 16 35 27 Q38 37 44 41 Q34 42 27 33 Q26 45 13 53 C17 35 8 32 7 19 Q4 11 -2 7 L-8 5 Z", wash(c, 0, -3, 32, 42, cloth.soft, cloth.base, cloth.dark), ink, 1.45);
			stroke(c, "M-37 29 Q-28 27 -22 19 M-22 31 Q-14 28 -9 17 M10 12 C9 25 20 34 16 46 Q26 35 25 25 Q32 34 38 38", gold, 1.3);
			bambooSprig(c, 22, 25, .85, -.24);
			stroke(c, "M-11 1 Q-5 9 5 5", gold, 1.75);
			oval(c, -7, 6, 3.3, 2.7, paleGold);
			oval(c, -7, 6, 1.8, 1.45, "#608977");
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
		for (const [i, tip] of [
			-44,
			-35,
			-28,
			-18,
			-11,
			-2,
			8,
			16,
			29,
			35,
			43
		].entries()) {
			const root = tip * .24, mid = tip * .78, end = tip + swing * 1.8;
			const length = 76 - Math.abs(tip) * .41 - i % 3 * 3;
			c.beginPath();
			c.moveTo(root - 2, -6);
			c.quadraticCurveTo(mid - 4, 16, end - 3, length - 9);
			c.lineTo(end, length);
			c.quadraticCurveTo(mid + 2, 20, root + 1, -6);
			c.closePath();
			c.fillStyle = i % 2 ? "#9b7a4a" : "#c6a36a";
			c.fill();
			c.beginPath();
			c.moveTo(mid * .45, 7);
			c.quadraticCurveTo(mid, 23, end - 1, length - 5);
			c.lineWidth = i % 3 === 0 ? 1.5 : .85;
			c.strokeStyle = "#ecd09b";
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
			shape(c, "M-20 -6 Q-3 -1 19 -6 C19 1 19 8 25 14 Q21 19 14 20 L9 17 Q4 21 -2 24 Q-14 23 -25 17 Q-21 8 -20 -6 Z", wash(c, -22, 0, 14, 20, "#fff3d4", "#d9d7c2", "#afbdac"), "#697a71");
			stroke(c, rear ? "M-22 15 Q-9 21 -2 20 Q7 18 11 14 M15 16 L21 14" : "M13 -2 Q10 13 -3 20 Q-14 20 -22 15 M14 17 L21 14", "#a69067", 1.2);
		} else {
			shape(c, "M-18 -6 C-20 7 -27 32 -37 47 Q-28 53 -18 51 Q-8 58 -1 53 Q9 60 20 52 Q29 53 34 46 Q24 14 18 -5 Z", wash(c, -30, 8, 26, 47, color.shade, color.dark, color.shade), ink, 1.4);
			shape(c, "M-13 -1 Q-8 3 6 1 Q4 23 13 50 Q6 55 -1 53 Q-9 56 -18 52 Q-9 26 -13 -1 Z", wash(c, -10, 5, 7, 43, "#dad5b1", "#faf3d9", "#bdcbb8"), "#7d9488", .85);
			stroke(c, "M-5 9 Q-2 28 -9 47 M1 18 Q0 34 5 47", "#b1b8a2", .9);
			shape(c, "M-19 -5 Q-7 -1 1 -3 C4 13 -3 29 -13 48 Q-24 54 -39 45 C-29 35 -26 18 -25 11 Z", wash(c, -32, 8, -5, 41, color.light, color.base, color.shade), ink, 1.2);
			shape(c, "M2 -6 Q15 -5 20 -3 C21 11 25 34 39 43 Q30 52 16 50 L7 54 C9 33 2 22 -5 13 Q-8 2 2 -6 Z", wash(c, 2, 7, 31, 45, color.shade, color.base, color.soft), ink, 1.25);
			shape(c, "M-17 3 Q-19 24 -31 42 C-21 37 -16 24 -15 17 Z", color.soft);
			shape(c, "M10 5 C10 21 16 38 25 46 Q18 47 16 40 Q12 22 7 17 Z", color.shade);
			stroke(c, "M-36 44 Q-26 50 -14 45 M9 49 Q10 34 -1 14 M17 46 Q28 48 35 42", gold, 1.55);
			if (!rear) cloud(c, 26, 39, .52, paleGold);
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
	function trainingSash(c, cloth, rear, turn, swing) {
		shape(c, "M-18 27 C-6 30 8 31 19 27 L18 35 Q1 41 -18 35 Z", wash(c, -11, 27, 9, 38, "#51696c", cloth.shade, "#344d53"), ink, 1.1);
		stroke(c, "M-16 32 Q-7 34 4 32 Q12 31 17 30", "#94a69a", 1);
		c.save();
		c.translate(rear ? -14 : -9 + turn * 11, 34);
		c.rotate(swing * .065);
		shape(c, "M1 -3 C-2 4 -5 9 -12 11 L-16 16 Q-7 17 0 9 L-2 24 L3 22 Q7 12 5 0 Z", wash(c, -4, 0, 2, 18, "#80938b", "#526c70", cloth.dark), ink, 1);
		shape(c, "M-4 -1 Q0 -5 5 -1 L4 3 L0 5 L-4 2 Z", "#778e85", ink, .85);
		c.restore();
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
		const bell = robe ? "M-5 -5 Q2 -8 9 -2 C15 2 15 14 18 19 Q22 27 28 29 C26 36 21 42 11 46 Q0 49 -6 45 Q-1 38 -1 31 C-2 23 -8 16 -9 10 Q-11 0 -5 -5 Z" : "M-3 -4 Q6 -6 11 4 L16 20 Q12 25 6 26 Q4 18 -6 11 Q-8 0 -3 -4 Z";
		const cuffY = robe ? 38 : 34;
		const cuffX = robe ? 20 : 14;
		if (!robe) {
			shape(c, "M6 20 Q11 19 15 16 Q18 21 17 27 L19 35 Q16 39 11 37 Q9 35 9 31 L5 25 Z", wash(c, 5, 22, 18, 34, skin.light, skin.base, skin.shadow), skin.line, 1.05);
			if (!fisher) {
				shape(c, "M7 23 Q12 24 17 19 L18 30 Q14 35 10 33 Z", wash(c, 7, 22, 18, 31, "#91a59f", "#536d70"), ink, .95);
				stroke(c, "M9 26 L16 27 L11 30 M12 32 L17 29", "#c1c7ab", 1.05);
			}
		}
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
			shape(c, "M-3 3 Q7 4 11 17 C7 13 3 13 -1 11 Q-4 8 -3 3 Z", color.light);
			shape(c, "M2 18 Q1 29 3 33 Q9 36 15 30 Q6 32 5 28 Z", color.shade);
			shape(c, "M-4 40 C7 40 17 31 24 25 L28 30 Q23 41 11 45 Q3 49 -6 45 Z", wash(c, -5, 40, 21, 32, "#abc1b2", "#e3e4c9", "#fff0d1"), color.shade, 1);
			stroke(c, "M-3 42 Q9 44 25 29", gold, 1.45);
			shape(c, "M-3 45 Q10 46 25 34 Q20 42 10 46 Q3 48 -3 45 Z", color.dark);
			cloud(c, 9, 24, .43, color.light);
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
		const crown = "M-68 50 C-55 45 -44 39 -32 27 Q-16 13 -8 10 Q-2 6 5 9 C15 13 24 25 39 31 Q55 38 68 41 Q67 45 58 48 C34 56 -6 61 -35 58 Q-56 58 -68 53 Z";
		shape(c, crown, wash(c, -35, 12, 37, 54, "#fff0c6", "#e3cb98", "#c7a26e", "#997547"), "#755c40", 1.35);
		c.save();
		c.clip(path(crown));
		stroke(c, "M-7 13 Q-28 38 -59 49 M-3 13 Q-16 33 -40 52 M5 13 Q13 34 25 50 M8 13 Q22 31 45 45", "#b28e5f", 1.05);
		stroke(c, "M-17 18 Q-1 23 14 19 M-31 29 Q-3 35 28 28 M-45 38 Q-18 45 6 42 M11 41 Q33 38 45 34", "#f5dfab", 1.3);
		stroke(c, "M-30 31 Q-15 34 -5 34 M16 43 Q38 40 50 36", "#ba9966", .8);
		shape(c, "M-69 51 Q-34 56 1 51 C26 48 48 44 70 39 L71 44 Q18 65 -49 60 L-69 56Z", wash(c, 0, 42, 2, 58, "#826745", "#a58756", "#dac188"));
		stroke(c, "M-65 52 C-26 60 32 50 64 43", "#f4e0a9", 1.6);
		c.restore();
		shape(c, "M-16 15 Q-10 10 -8 9 Q-2 4 5 8 L12 13 Q7 17 -9 18 Z", wash(c, -8, 7, 8, 18, "#9baf8d", "#556e61", "#4a6157"), "#73674f", 1);
		stroke(c, "M-14 16 Q1 20 12 14", "#e1c386", 1.35);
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
			if (robe) belt(c, cloth, false, 0, 0);
			else trainingSash(c, cloth, false, 0, 0);
		}
		foldedLeg(c, cloth, 1, robe, fisher);
		c.save();
		c.translate(0, 3);
		foldedLeg(c, cloth, -1, robe, fisher);
		c.restore();
		if (robe) {
			shape(c, "M-13 35 Q-9 40 0 39 C7 45 21 49 33 49 Q44 50 48 57 Q38 64 19 61 C4 59 -9 52 -26 55 Q-34 56 -39 54 Q-28 41 -13 35 Z", wash(c, -25, 37, 31, 62, cloth.soft, cloth.base, cloth.shade), cloth.dark, 1.15);
			stroke(c, "M-34 52 C-15 46 -4 53 13 57 Q33 63 44 56", gold, 1.35);
			stroke(c, "M-12 38 Q-8 46 8 49 Q2 45 -1 41", cloth.light, .95);
		}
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
	function drawIllustratedBody(c, look, dye, direction, phase, drawHead, showHat = true) {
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
			const hipX = 128 + side * 12 * depth;
			const footX = hipX + lateral * (side === near ? -3 : 3) + step * 14 * lateral;
			const footY = 240 + (side === near ? 1 : -1) + step * 3 * depth - Math.max(0, step) * 7;
			if (!look.robe && !bamboo && !fisher) trainingTrouser(c, hipX, 171 + bob, footX, footY - 21, side === near);
			c.save();
			c.translate(footX, footY);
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
			if (look.robe) belt(c, cloth, rear, lateral, swing);
			else trainingSash(c, cloth, rear, lateral, swing);
		}
		c.restore();
		if (fisher) {
			drawArm(near);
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
		if (!fisher) drawArm(near);
		if (bamboo) {
			c.save();
			c.translate(128, 134 + bob);
			bambooMantle(c, cloth, rear, lateral, swing);
			c.restore();
		}
		c.save();
		c.translate(lateral * swing * .55, bob);
		drawHead();
		if (look.hat && showHat) hat(c, yaw, rear);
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
	const swatchViews = {
		head: {
			x: 51.5,
			y: 5,
			width: 153,
			height: 153
		},
		shape: {
			x: 68,
			y: 26,
			width: 120,
			height: 120
		},
		eyes: {
			x: 89,
			y: 70,
			width: 78,
			height: 39
		}
	};
	function paintAvatar(canvas, look, dye, direction, size, walking, pixelRatio, pose = "standing", focus = "head") {
		const face = look.face ?? defaultCultivationFace;
		const frames = walking && !(size === "portrait" || size === "swatch") && pose === "standing" ? 13 : 1;
		const halfStride = 6;
		const columns = frames > 1 ? 7 : 1;
		const rows = frames > 1 ? 2 : 1;
		const logicalSize = {
			large: 304,
			portrait: 192,
			swatch: 56,
			small: 64,
			map: 108
		}[size];
		const pixels = Math.min(Math.floor(4095 / columns), Math.round(logicalSize * Math.max(1, Math.min(2, pixelRatio))));
		const swatch = swatchViews[focus];
		canvas.width = pixels * columns;
		canvas.height = size === "swatch" ? Math.round(pixels * swatch.height / swatch.width) : pixels * rows;
		const ctx = canvas.getContext("2d");
		if (!ctx) throw new Error("无法绘制角色");
		for (let i = 0; i < frames; i++) {
			ctx.save();
			try {
				const column = i === 0 ? 0 : (i - 1) % halfStride + 1;
				ctx.translate(column * pixels, i > halfStride ? pixels : 0);
				ctx.beginPath();
				ctx.rect(0, 0, pixels, pixels);
				ctx.clip();
				if (size === "swatch") {
					ctx.scale(pixels / swatch.width, pixels / swatch.width);
					ctx.translate(-swatch.x, -swatch.y);
					drawIllustratedHead(ctx, face, "s", false);
				} else if (size === "portrait") {
					ctx.scale(pixels / 157, pixels / 157);
					ctx.translate(-49.5, -2);
					drawIllustratedBody(ctx, look, dye, "s", null, () => drawIllustratedHead(ctx, face, "s", false), false);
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
