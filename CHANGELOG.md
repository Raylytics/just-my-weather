# Changelog

All notable changes to this project are documented in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).
Entries are generated from Conventional Commits by [git-cliff](https://git-cliff.org).

## [0.5.4] - 2026-12-30

### Added

- **glance:** Make the place name a module that moves and resizes (#110) ([31b23f8](https://github.com/Raylytics/just-my-weather/commit/31b23f82e69681ceb178dcd25600ece1c2e43f48))

### Fixed

- **glance:** Show the city's everyday name, not in capitals (#111) ([3244668](https://github.com/Raylytics/just-my-weather/commit/32446681ef9a9b633a61c8459cae0c338895c3ec))
- **ui:** Make Advanced in Settings a drop-down, not a switch (#112) ([3cac110](https://github.com/Raylytics/just-my-weather/commit/3cac110066fc70edf76a8a3308b5f73df2ed2b0c))

[0.5.4]: https://github.com/Raylytics/just-my-weather/compare/v0.5.3...v0.5.4
## [0.5.3] - 2026-12-28

### Added

- **alerts:** Snooze a personal alert from its notification (#52) ([718b7ae](https://github.com/Raylytics/just-my-weather/commit/718b7aed3b9c31a130b8c0c774bf6f84f31ff258))
- **ui:** Save and switch between Customize profiles (#53) ([deb5368](https://github.com/Raylytics/just-my-weather/commit/deb53680ec2b0f110bddfbfb45512f2a9b00e784))
- **alerts:** Give each personal alert its own sound (#54) ([fa21ad6](https://github.com/Raylytics/just-my-weather/commit/fa21ad6f98f6d01853085ab5ee163687d4796149))
- **ios:** Return to AdMob behind Google's consent platform (#58) ([357b067](https://github.com/Raylytics/just-my-weather/commit/357b0675f62217a7bce78ceb77c6e50c5ad9ff84))
- **ios:** Ask the consent platform again after a failed request (#64) ([fef29dc](https://github.com/Raylytics/just-my-weather/commit/fef29dcf770c05ad1c37978655b1ba18978f8235))
- **android:** Serve the banner through Google Mobile Ads again (#102) ([4441bb8](https://github.com/Raylytics/just-my-weather/commit/4441bb856c72a7ecd0fb49e325b6d41c0dbb505b))

### Fixed

- **glance:** Hourly strip starts next hour, matched to the reading (#49) ([68cabaa](https://github.com/Raylytics/just-my-weather/commit/68cabaa0c4aac30332621bac5a8e65f49d6da3cf))
- **ios:** Ask to track only after a yes on the consent form (#56) ([3caa6b3](https://github.com/Raylytics/just-my-weather/commit/3caa6b392497a31117cea92fe88d3bcca75fab6c))
- **glance:** Leave arrange mode on a tap in an empty grid cell (#60) ([dfc3da5](https://github.com/Raylytics/just-my-weather/commit/dfc3da5882e647eb7c72256fb026715320fef460))
- **release:** Rehearse the iOS cut with the next build number (#61) ([004ce51](https://github.com/Raylytics/just-my-weather/commit/004ce5111d9e45dd38a64a272fd184bffcfcd8f0))
- **alerts:** Remind after a snooze with no check during it (#68) ([8b84949](https://github.com/Raylytics/just-my-weather/commit/8b84949b562ed1417e0a3a6dd1b4d7e279c537fb))
- **ios:** Keep a stored refusal closed where no form applies (#70) ([6511f45](https://github.com/Raylytics/just-my-weather/commit/6511f4583e9b527544ff3d83a176d1f61335a39e))
- **alerts:** Come back soon after an NWS server error (#72) ([a3a0842](https://github.com/Raylytics/just-my-weather/commit/a3a0842c67e5263fb0a2ee29b5cf9b61a4ccbe54))
- **forecast:** Show the forecast in an hour's detail sheet (#73) ([3553f0d](https://github.com/Raylytics/just-my-weather/commit/3553f0d68e2c92a68f5d55885659d514a95bd76c))
- **alerts:** Read a quiet hour off the clock as the default (#74) ([cba58e2](https://github.com/Raylytics/just-my-weather/commit/cba58e276e467c54ebdc9eb73d36b7ae0039d6b0))
- **glance:** Take a wind's direction from where its speed is (#75) ([5a2b599](https://github.com/Raylytics/just-my-weather/commit/5a2b59932f1cf9b9458c9266f69a56dafb5d2108))
- **ios:** Ask nothing more once Remove ads is bought (#80) ([accc71a](https://github.com/Raylytics/just-my-weather/commit/accc71ae0ddeea15f29b297c0bc171a7618117c7))
- **shared:** Keep the layout when one stored module entry is unreadable (#77) ([ad9fc4b](https://github.com/Raylytics/just-my-weather/commit/ad9fc4b5051f9429afc2be42d3c2598fb00fe9a3))
- **alerts:** Open the app when an alert's notification is tapped (#78) ([b8ddc21](https://github.com/Raylytics/just-my-weather/commit/b8ddc21d5e0c6121b8d7148eaf25eca0869bbca9))
- **alerts:** Come back soon after a MET Norway server error (#81) ([6e481fa](https://github.com/Raylytics/just-my-weather/commit/6e481faa980f967caf4aa337d9e912f1fda94b01))
- **shared:** Rewrite only the saved profile a change is about (#85) ([521921f](https://github.com/Raylytics/just-my-weather/commit/521921f6c8a27aace3ba83434b66cc267154eba9))
- **alerts:** Keep Resume on the row beside a snoozed alert (#89) ([c3bcbcb](https://github.com/Raylytics/just-my-weather/commit/c3bcbcb0f8aeab6db15f7004db3999be6169c61b))
- **alerts:** Post a new safety alert once when two checks overlap (#90) ([d2663ce](https://github.com/Raylytics/just-my-weather/commit/d2663ceb81cf6ea624c9e2feb727632bf21d600f))
- **shared:** Set an unreadable settings file aside and still open (#91) ([bdf9120](https://github.com/Raylytics/just-my-weather/commit/bdf9120698fc74bdc8788192f3cd8c9860cb966f))
- **ios:** Keep a rehearsal's build out of the upload path (#95) ([cafff20](https://github.com/Raylytics/just-my-weather/commit/cafff20d128277befb7b7b6edb1e25ff2e8be2d8))
- **android:** Keep release notes on a promote; check early (#96) ([a5b12b4](https://github.com/Raylytics/just-my-weather/commit/a5b12b48e129adb5283b40757e8c145c75a600c3))
- **ios:** Ask again when the consent form fails to show (#99) ([f83ee6e](https://github.com/Raylytics/just-my-weather/commit/f83ee6e88ebaa512c5f02388b83ea3dd65ab6469))
- **release:** Release through a pull request, then tag (#100) ([7f4a952](https://github.com/Raylytics/just-my-weather/commit/7f4a952b7fd71442d64680b6c6dbbcd89152edcf))
- **release:** Refuse a tag whose changelog misses a change (#103) ([033b892](https://github.com/Raylytics/just-my-weather/commit/033b89287374af2c2cc9348c059e4b3a52ffb30c))
- **release:** Ask GitHub about main by its full commit id (#107) ([931ffe5](https://github.com/Raylytics/just-my-weather/commit/931ffe5f4bde9e076cb1d3a40e738e91f2a9ad4c))

### Changed

- **ios:** Put the ad SDKs behind seams and test the order of events (#63) ([e0f1ce6](https://github.com/Raylytics/just-my-weather/commit/e0f1ce693da4bc413e4d3175aa62c20ceaa50bf5))

[0.5.3]: https://github.com/Raylytics/just-my-weather/compare/v0.5.2...v0.5.3
## [0.5.2] - 2026-12-11

### Added

- **glance:** Label the one-cell vs. yesterday rows H and L (#39) ([b5cee91](https://github.com/Raylytics/just-my-weather/commit/b5cee91badbee47010f4233d119a486512f457c7))
- **glance:** Add a vs. tomorrow module (#42) ([2f9b59d](https://github.com/Raylytics/just-my-weather/commit/2f9b59d0fb8b8d90009dff3d28a2a32897af8833))

### Fixed

- **glance:** Count what the day has already measured in vs. yesterday (#37) ([ff8feac](https://github.com/Raylytics/just-my-weather/commit/ff8feac3a5b7fd47161303c7aa208cd2f0377a1d))
- **glance:** Show the measured high once the daytime is over (#41) ([e43f796](https://github.com/Raylytics/just-my-weather/commit/e43f796cca66fda1349c9145b8d5da820b82fa92))
- **glance:** Add a new module beside its partner on upgrade (#43) ([1a5900d](https://github.com/Raylytics/just-my-weather/commit/1a5900d6fc2c9701af8cc3315c64c4820a00b9f6))
- **glance:** Fill a missing current value from the forecast (#47) ([ad5723a](https://github.com/Raylytics/just-my-weather/commit/ad5723a176145f20cde89e7f6b07381368b61d30))

[0.5.2]: https://github.com/Raylytics/just-my-weather/compare/v0.5.1...v0.5.2
## [0.5.1] - 2026-12-07

### Added

- **ads:** Appodeal behind the InMobi CMP replaces AdMob and UMP (#10) ([8da748c](https://github.com/Raylytics/just-my-weather/commit/8da748c1b5f975e53c162d36bf0cf7b1324a922c))
- 0.5.1 — Appodeal ads, vs. yesterday, update interval (#26) ([815a55f](https://github.com/Raylytics/just-my-weather/commit/815a55fbb2fcd00f05a3bd199499222dc1e6eb9c))

### Fixed

- **ios:** Repair Appodeal plists in the archive and validate IPAs (#11) ([cf2b5f7](https://github.com/Raylytics/just-my-weather/commit/cf2b5f70ea9627b9feee7e26b70e8a1d87ca18ce))
- **lint:** Make Android Lint green and run it in CI (#14) ([41a1587](https://github.com/Raylytics/just-my-weather/commit/41a1587d21f9e4c1bf601489af3af512baeb8087))
- **ads:** Wait for the store before consent for a reinstalled owner (#28) ([93480fc](https://github.com/Raylytics/just-my-weather/commit/93480fc02f4e96fa191852d55873430bc1554bdb))
- **ui:** Keep the action bar on one row on an iPhone 16 (#31) ([7ead909](https://github.com/Raylytics/just-my-weather/commit/7ead9093e2e9c81a1f63c64a999cfa36baa8b447))
- **glance:** Stand in for a station that has stopped reporting (#33) ([f309c00](https://github.com/Raylytics/just-my-weather/commit/f309c003b9e71a82b4e56bc1853ccfc62d73af9b))
- **glance:** Align vs. yesterday rows and narrow the resize handle (#35) ([c71e5c6](https://github.com/Raylytics/just-my-weather/commit/c71e5c685aa463f4ffc5ca797a8bf011a5efa6b8))

[0.5.1]: https://github.com/Raylytics/just-my-weather/compare/v0.4.1...v0.5.1
## [0.4.1] - 2026-10-18

### Added

- Home view modes — Now / Hourly / Daily toggle with configurable default ([a7afb79](https://github.com/Raylytics/just-my-weather/commit/a7afb79ec0e43694fbcf3efdbb9a38ec961fafa6))
- Daily high/low + stacked layout options; date-grouped hourly strip ([c4f87c5](https://github.com/Raylytics/just-my-weather/commit/c4f87c5ec3f40a2dbdba68d756b809ad8126a39d))
- Now hero always leads; hourly default; stacked hourly; accent swatch chips ([1f5fbeb](https://github.com/Raylytics/just-my-weather/commit/1f5fbeb502a4b8399145805270fc6dbf929fc193))
- Optional weather hand-off to Gadgetbridge ([3c0df01](https://github.com/Raylytics/just-my-weather/commit/3c0df0139938200442814fbdfae89580c5271d7d))
- Let the user pick the quiet-hours window ([9d99dbe](https://github.com/Raylytics/just-my-weather/commit/9d99dbecc91505aefd66d70fb47a74f1a83c884e))
- Show active NWS safety alerts on the glance ([90b137a](https://github.com/Raylytics/just-my-weather/commit/90b137af73440e0ed4c84658456ab63741512c8b))
- Open on the last reading instead of a blank "…" ([b56d484](https://github.com/Raylytics/just-my-weather/commit/b56d484c451a12dfa57c65d2273aa84b5ffe8ae0))
- Show how old the reading is, beside the time it was taken ([93d8202](https://github.com/Raylytics/just-my-weather/commit/93d82025d54aec952891ada5113373ea3750f60d))
- Show the next sunrise and sunset, for those who want them ([559580f](https://github.com/Raylytics/just-my-weather/commit/559580fb7414cb6ab6fd20893e29880da10bd19e))
- Show sun times as day rows, like the daily forecast ([5eaf60d](https://github.com/Raylytics/just-my-weather/commit/5eaf60dae6bac45c03e296ff3c93357ab822d60b))
- Home glance becomes a 4-column modular flow grid with launcher-style arrange mode ([39aad42](https://github.com/Raylytics/just-my-weather/commit/39aad4238b21a143cd0cde1c5dccb70858ebc041))
- The forecast becomes the second grid, carrying its own framing toggle ([57c35bb](https://github.com/Raylytics/just-my-weather/commit/57c35bb3af9d51eca0e3aec96df97b43e530b75b))
- Saved places — offline search over a bundled gazetteer ([6de036f](https://github.com/Raylytics/just-my-weather/commit/6de036f21ba72052e09b7e008e562334e7f2b2a6))
- Sun times become a glance module, on a catalog that admits more than readings ([a9afd3c](https://github.com/Raylytics/just-my-weather/commit/a9afd3ca01b891efa0485c131a74b451c6201f7c))
- The forecast is a bounded box that scrolls inside itself, and hourly says what it will be like ([ac1e888](https://github.com/Raylytics/just-my-weather/commit/ac1e8885a568ea993a44d2ae1d38ffce74eb99e2))
- Once the tiles are wiggling, a plain drag moves one ([8bc407a](https://github.com/Raylytics/just-my-weather/commit/8bc407a444efcec024c06c2a0483fcf9a7eaec2f))
- A tile's value fits its width, drops land instead of appearing, and arrange mode says what it does ([bba9143](https://github.com/Raylytics/just-my-weather/commit/bba91434f89000c51038b420284f773110ccb3e6))
- Resize a tile by dragging its corner, on a lattice with per-module floors ([9e1167d](https://github.com/Raylytics/just-my-weather/commit/9e1167d94728845b61d26c07e659a061182822cb))
- The forecast is a module on the lattice, moved and resized like every tile ([a180ef9](https://github.com/Raylytics/just-my-weather/commit/a180ef9c87e5e9f1a6b6913fa1490fd115851a7f))
- Tap a tile for the whole of what is tracked behind it ([30ef6ab](https://github.com/Raylytics/just-my-weather/commit/30ef6ab7d7ac0cc18e0a00829a9b4affd1a1c942))
- Every hourly tile names its day — '7 pm 9/6' ([06b1c3a](https://github.com/Raylytics/just-my-weather/commit/06b1c3a2a6a8cc73588e97c8cfd9b9656e3f6858))
- How many hours the hourly forecast shows is a setting, 4 to 168 ([731025f](https://github.com/Raylytics/just-my-weather/commit/731025fb9d917552c3af9ade379a76ff0e5fe154))
- A Feels-like tile, zoned forecast tiles, and toggles for what they show ([86fe473](https://github.com/Raylytics/just-my-weather/commit/86fe47302466e22ec53c739575fb5ee322fb508b))
- Times read in the phone's clock by default, the place's on request; rain chance joins the conditions line ([80c96a3](https://github.com/Raylytics/just-my-weather/commit/80c96a3b826e204b2aa9040b1a35e3c01c7e467c))
- A leading Tonight shows today's high from the warmest remaining hour ([a94196c](https://github.com/Raylytics/just-my-weather/commit/a94196ca6ab8b2d5ef851900dc75c89e0a2d2f35))
- Hourly tiles spend their height on the words ([0c10e74](https://github.com/Raylytics/just-my-weather/commit/0c10e74eb0904ee5b36ab9f9ba7a3ddec2d76ea8))
- How many days the daily forecast shows is a setting, 1 to 7 ([4ad4c00](https://github.com/Raylytics/just-my-weather/commit/4ad4c00b1991b8cacc2f23305684513d97d24f16))
- The daily forecast reaches fourteen days — NWS for the first seven, Open-Meteo after ([0ae61ac](https://github.com/Raylytics/just-my-weather/commit/0ae61acb0c57770d7843abe10b8019c01e6a7c46))
- **release:** Play Store launch kit — listing, privacy policy, graphics, release scripts ([68fed2b](https://github.com/Raylytics/just-my-weather/commit/68fed2ba4f8fabdacc3621bbf364f20381414ad0))
- **alerts:** A rule can fire once, up to N times (99 max), or every time ([7601603](https://github.com/Raylytics/just-my-weather/commit/760160361c4d1f121828d0dfaf0d98ccfdadfb4b))
- **store:** The app name is Just My Weather; the listing targets 'modular weather app' and 'custom weather' ([ff27604](https://github.com/Raylytics/just-my-weather/commit/ff276040c02ed4a074a4a1df7c310e21af2f6e61))
- **arrange:** A still one-second hold on a tile leaves arrange mode ([73aaa0e](https://github.com/Raylytics/just-my-weather/commit/73aaa0e0850814627d6ce7fe7cfdd0dc8fbb03b0))
- **settings:** App Settings screen, bug report and idea forms ([c5feed7](https://github.com/Raylytics/just-my-weather/commit/c5feed73abfe962cca959843869860475348c6a4))
- **settings:** About section — privacy policy, source, data attribution ([fb093cd](https://github.com/Raylytics/just-my-weather/commit/fb093cda59980ea23ca80a6aaeffc199a327e350))
- **forecast:** Days 8-9 come from MET Norway; the daily cap is nine ([858e47c](https://github.com/Raylytics/just-my-weather/commit/858e47c2c60130913bd513fdf2034652b784cd10))
- **ads:** One banner at the foot of the glance, and a $0.99 Remove Ads purchase ([fddc0b4](https://github.com/Raylytics/just-my-weather/commit/fddc0b4eda84cbfed0111af048aa34b2d647ff42))
- **sun:** Choose how many days the sun table shows; it scrolls inside the tile ([e1276ff](https://github.com/Raylytics/just-my-weather/commit/e1276ff6add88f0df66d810bb77af4a1ff22a2e4))
- **alerts:** Confirm a new rule with a snackbar; label the settings that apply to every alert ([004851a](https://github.com/Raylytics/just-my-weather/commit/004851ab97e0e75f4b1db49d7152b72d66f06338))
- **settings:** A Rate row under Help that opens the Play listing ([f841396](https://github.com/Raylytics/just-my-weather/commit/f841396d984f64c9755c946222faaaea4471d4b3))
- **widget:** Home screen widgets — one glance tile each, customizable like the glance (0.3.0) ([51589a3](https://github.com/Raylytics/just-my-weather/commit/51589a35b937030d5e5eea4bd513c2efbd70443e))
- **settings:** Idea form under Help; Gadgetbridge folded under an Advanced switch ([c796377](https://github.com/Raylytics/just-my-weather/commit/c796377296cc7a0e8c8f19377f5d6a9791f5cc28))
- **data:** Route places outside NWS territory to MET Norway ([a024544](https://github.com/Raylytics/just-my-weather/commit/a024544cf916f2bca7e07ebb78f10424916ff2d7))
- **daily:** MET's days are the Daily view outside NWS territory ([c73b958](https://github.com/Raylytics/just-my-weather/commit/c73b95895a2ddabdd681b057d8a32a9d612672af))
- **places:** Worldwide gazetteer, with a country and zone per place ([2c049f9](https://github.com/Raylytics/just-my-weather/commit/2c049f9b5e9c9e467625d75ec67ed4b039b42f7d))
- **region:** Units, dates and ads follow the region, chosen automatically ([21c73ce](https://github.com/Raylytics/just-my-weather/commit/21c73cee85aa1d48450564a38bf8398c1c6fdbd5))
- **alerts:** Explain, rather than offer, official alerts outside NWS territory ([3f64b3b](https://github.com/Raylytics/just-my-weather/commit/3f64b3b8f50eeb969c079c05ad7adb53cbc79da9))
- **arrange:** Halve the hold that leaves arrange mode (1s → 500ms) ([7c283af](https://github.com/Raylytics/just-my-weather/commit/7c283af3927e59b538a19c50279ad2bb9c6dd0a4))
- **ads:** Google's UMP consent SDK decides when ads may run (5fm.14) ([f9ebaeb](https://github.com/Raylytics/just-my-weather/commit/f9ebaebc5841125f39f24b0275ecfe1f59d8f734))
- **places:** Boxed place name on the glance; Places in App Settings ([abe25d0](https://github.com/Raylytics/just-my-weather/commit/abe25d0a7c0ef9e5d2b2933460936d8bf7c598ea))
- **ui:** A quiet scrollbar on boxes that scroll ([d943e64](https://github.com/Raylytics/just-my-weather/commit/d943e64ef0fff25ade9198b9da2772e8497d82cd))
- **shared:** The UI's words live in one shared string catalog ([3a7419b](https://github.com/Raylytics/just-my-weather/commit/3a7419be9a2006d09e94cef1a056d2bb0bf0fa2c))
- **ads:** Let the consent SDK decide personalization, as open-frame does ([da74242](https://github.com/Raylytics/just-my-weather/commit/da742420538958fa1d856b38921f7534f22eed35))
- **shared:** The iOS side of the shared code, and what it asked of common ([ab17f5d](https://github.com/Raylytics/just-my-weather/commit/ab17f5d9f6bf723ae50f66c4d5e43ae20b36d627))
- **ios:** The iOS app — a SwiftUI host for the shared UI, and its twins ([dea77a8](https://github.com/Raylytics/just-my-weather/commit/dea77a87cbd6456150af5d2621d6d141f49c328d))
- **ios:** App Settings links the iOS privacy policy on iPhone ([84ba072](https://github.com/Raylytics/just-my-weather/commit/84ba07289119dfb30b3b910d5d298bc837779e66))
- **ios:** App Store product id and App Store id from the ASC record ([c5c7e30](https://github.com/Raylytics/just-my-weather/commit/c5c7e3025a5a821968d712640ab483c5e3a21ece))
- **ui:** A faint outline on in-content buttons ([e017a3f](https://github.com/Raylytics/just-my-weather/commit/e017a3fbf619ba5b2530eb50bcc5d4fb4b7503b4))
- **customize:** Fold each setting to a line, and preview density ([a191165](https://github.com/Raylytics/just-my-weather/commit/a191165846777b5adfe26284e7a2350e042920eb))
- **arrange:** A full-width tile crosses a whole row at a time ([3a6bd4c](https://github.com/Raylytics/just-my-weather/commit/3a6bd4cb5a97b00f32fc6469ac9095a916a24b4e))
- **customize:** Collapsible modules, modules first, density under Look, which-clock picker ([4750cc7](https://github.com/Raylytics/just-my-weather/commit/4750cc75490c740175803d9694a4d6dd0de4b68d))
- **customize:** ↑/↓ step along the glance like the drag, and say so (just-my-weather-9mf) ([6797af0](https://github.com/Raylytics/just-my-weather/commit/6797af0aede61b8bdc03a63f98e2e4c68ef7d601))
- **glance:** Humidity, dew point and visibility as modules, off by default (just-my-weather-bs0) ([8727f21](https://github.com/Raylytics/just-my-weather/commit/8727f2170f34a00482cabf65cdd23fe3267ec16c))
- **whatsnew:** A once-per-update sheet over the glance; 0.4.1's calls out the new modules (just-my-weather-7lz) ([1f60593](https://github.com/Raylytics/just-my-weather/commit/1f60593c980e168f15a2e19bdde0d2941c709a48))

### Fixed

- System-bar icon contrast follows the app's theme mood ([c4cd3c4](https://github.com/Raylytics/just-my-weather/commit/c4cd3c4fe023e61f99186f96a0727158c2cfd1c7))
- Keep the API 24/25 nav-bar scrim in the light bar style ([3973d6d](https://github.com/Raylytics/just-my-weather/commit/3973d6dfbc1ff65779f7fce9841ed258926d57d5))
- Isolate per-mode forecast errors and serialise the refresh clear ([f16b24c](https://github.com/Raylytics/just-my-weather/commit/f16b24c3c2c8e5daefee9edf80bfb096b7ea9ed9))
- Restore same-chip tap-to-retry + test the refresh resurrection race ([1e3f192](https://github.com/Raylytics/just-my-weather/commit/1e3f1924e9afd9ae332ccfbef9449fa706822bbd))
- Codec named reads, glance scroll fallback, memoized reshaping ([e9284fe](https://github.com/Raylytics/just-my-weather/commit/e9284feb9ab5764830ec8a44d497cd1f32aad633))
- Accent-label contrast crossover, lazy stacked hourly, default drift ([a7ccae4](https://github.com/Raylytics/just-my-weather/commit/a7ccae4c3c419d48b73a7bb6cea75f953e707de5))
- **docs:** An empty identity must own nothing ([2290c0a](https://github.com/Raylytics/just-my-weather/commit/2290c0a18527d4a1de064e3bf86f90398f7fcc55))
- **docs:** Don't orphan the emulator when the call is killed ([15a6c00](https://github.com/Raylytics/just-my-weather/commit/15a6c00f4cea1426020ff652390777173f4b79ca))
- Make the mixed-precipitation condition code reachable ([a2b0e3a](https://github.com/Raylytics/just-my-weather/commit/a2b0e3a47289cbbfcc4680edb7504f7d32d34ca8))
- Label the observed and forecast regions on the glance ([f6524c9](https://github.com/Raylytics/just-my-weather/commit/f6524c9e1f6b1f8a6b2bed87d8327df1f96a786d))
- Stop field values reading as tappable controls ([a7d5f96](https://github.com/Raylytics/just-my-weather/commit/a7d5f96281b3d08c15f59833a649adb1d4e77fa7))
- Stop a long label starving its value, and enlarge the quiet-hours target ([14e654b](https://github.com/Raylytics/just-my-weather/commit/14e654b670efb1c5c38032d3e81646d95ed57593))
- Stop the label/value row hard-capping each side at half ([7b914de](https://github.com/Raylytics/just-my-weather/commit/7b914de8dc890838befea6defe3d2f1ba4e69570))
- Make the "should the worker run?" decision one testable thing ([3c8ebf7](https://github.com/Raylytics/just-my-weather/commit/3c8ebf74d750b00e571dfb4fd15bd9f5b1705d44))
- Cap the row label against the real width, and test it ([0cf7e6d](https://github.com/Raylytics/just-my-weather/commit/0cf7e6db1d529b937c5c4940a0e5f40b3971ef1d))
- Don't let a background poll or a failed fetch cost you the reading ([e68dac1](https://github.com/Raylytics/just-my-weather/commit/e68dac1505608bab8c2f7f066030e9f5971757ad))
- Find the remembered reading on the failure path, not just the seed ([4645749](https://github.com/Raylytics/just-my-weather/commit/46457491fcb56377b4370a2a389ccc023291e640))
- Sample the clock when the age ticker starts, and only while resumed ([404194b](https://github.com/Raylytics/just-my-weather/commit/404194b37fb0f79ba82e31b26230055fef8d84f7))
- Stop relocating the user to New York whenever there is no fix ([3e087a9](https://github.com/Raylytics/just-my-weather/commit/3e087a9fa23021a4d0407c637a2a16b4a0cebe1e))
- Earn the day-long cap, and test the store the background poll depends on ([79b91cd](https://github.com/Raylytics/just-my-weather/commit/79b91cdded980e64994912fa6f41940100d4d570))
- Keep "next" next, and take the day name from the formatter's locale ([7ecac3a](https://github.com/Raylytics/just-my-weather/commit/7ecac3a4ef40466535332288312a70a7d04a309c))
- Tick the clock the sun row reads, not just the events it shows ([03c4e52](https://github.com/Raylytics/just-my-weather/commit/03c4e528f3be354786f89aa22ffaa8143d8539f2))
- Put a field's value beside its label, not against the far edge ([560feb4](https://github.com/Raylytics/just-my-weather/commit/560feb4b9be55dee0c0ad00b615b8bb14eefe8b0))
- Raise the remembered-reading cap to two days ([41169b9](https://github.com/Raylytics/just-my-weather/commit/41169b9498412824be269fe3bc9c0dfdf8a877e2))
- Key the point cache by rounded coordinate, and bound it ([9f34881](https://github.com/Raylytics/just-my-weather/commit/9f3488137f5b1d9fa7965e59dab5087ffb870a09))
- Reject coordinates that are not numbers, rather than throwing on them ([a5b7fb0](https://github.com/Raylytics/just-my-weather/commit/a5b7fb0b4e0b3b540d344de138d8ad88236d6cb2))
- Pin Refresh, Customize and Alerts to the bottom ([b10d860](https://github.com/Raylytics/just-my-weather/commit/b10d86069ebfb3c4c3130f7fde9487545ce465f9))
- Make ViewConfig edits atomic — transform inside DataStore.edit ([854b650](https://github.com/Raylytics/just-my-weather/commit/854b6507eb562b3cb18a76fe8df41d92e89190f9))
- Coordinate labels use a fixed locale, so a place keeps its identity ([b01a419](https://github.com/Raylytics/just-my-weather/commit/b01a4194781142767726dc7401a918fb6f2e007a))
- Times read in the place's timezone, not the phone's ([43e23a2](https://github.com/Raylytics/just-my-weather/commit/43e23a25d6636d0f30dcd5352550e1fb9ef0e583))
- Sun rows carry the zone they were computed in ([af54249](https://github.com/Raylytics/just-my-weather/commit/af542495d7f631a197325012048a3b17a8b9de81))
- Store the resolved zone with the rows, not the unknown that produced it ([9647f95](https://github.com/Raylytics/just-my-weather/commit/9647f953dee70a7f6dd18edea1a3425d64c14107))
- A drag cannot be stranded when arrange mode ends underneath it ([234b7bd](https://github.com/Raylytics/just-my-weather/commit/234b7bd67293e341b7a7e222ae0162a68f6d371e))
- The one-row sun pair gives each time half the tile, at a size that fits ([a2cbf96](https://github.com/Raylytics/just-my-weather/commit/a2cbf960329d2de0759c58da3b275b1838f5a40f))
- The detail sheet sizes to its content instead of opening half-way ([ae75871](https://github.com/Raylytics/just-my-weather/commit/ae758717aa39bfb591e492a411d32790adb5d52d))
- Forecast temperatures read straight across a row, and a cleaner hours slider ([5b998ad](https://github.com/Raylytics/just-my-weather/commit/5b998ad11957366af34d9b8ecc5c54d1d13d142c))
- A reading's time keeps its own zone in place mode; a tile without words still reserves its bottom zone ([2666978](https://github.com/Raylytics/just-my-weather/commit/26669782f79b6137faf08db08a993707b503c176))
- The Daily framing fetches the hours too, so Tonight can borrow today's high ([df5c497](https://github.com/Raylytics/just-my-weather/commit/df5c497ac8045c986a1dcf56b466c95fc4732dac))
- Forecast tiles really do spread top/middle/bottom, and the tile layout is a setting ([b19e6f2](https://github.com/Raylytics/just-my-weather/commit/b19e6f29c58bfe58602426341b68c434baab7dad))
- Every forecast row reserves the bottom zone, so the zones spread in one-line rows too ([cbe75ec](https://github.com/Raylytics/just-my-weather/commit/cbe75ec06f9ec5eb5ebd17f51ffb34b9629f98de))
- A forecast tile's conditions sit on the tile's bottom edge ([303443c](https://github.com/Raylytics/just-my-weather/commit/303443c95395e7127176d5ebb8c194dc1ffc406c))
- The forecast temperature is centred on the tile, and the rain chance leads the conditions line ([1d01811](https://github.com/Raylytics/just-my-weather/commit/1d018116acb05af0995bdee79e3da62437cd50ad))
- No dot after the rain chance, and day tiles reserve the lines they need ([3adcfaf](https://github.com/Raylytics/just-my-weather/commit/3adcfafd03c27941d1ecabd04665bb32f583f0cb))
- A forecast tile's top zone reserves a full label line, and the zoned-tile doc says what the layout does ([837caf4](https://github.com/Raylytics/just-my-weather/commit/837caf4a6704be3b1adecff6a37974d6c58f269d))
- A leading Tonight does not count against the daily-days budget ([456e0bb](https://github.com/Raylytics/just-my-weather/commit/456e0bb00b46d715e611555ecb4307dd13eade40))
- Forecast tiles drop the padding between the temperature and the words ([a77ea70](https://github.com/Raylytics/just-my-weather/commit/a77ea70aeb07fb775353e0ee34196276b3e08e06))
- The sun tile has no 'Sun' label ([b31ae20](https://github.com/Raylytics/just-my-weather/commit/b31ae208f10176b5a35eb9e56c3ef376f9b46ab7))
- The sun tile keeps its caption for a custom name and for the no-location state ([65d8b03](https://github.com/Raylytics/just-my-weather/commit/65d8b03fa0d95e7e552211e43a0daf56e9f08fec))
- **release:** Address roborev #5164 on the Play launch kit ([f633284](https://github.com/Raylytics/just-my-weather/commit/f6332841f90b37a31d4a3c01fb1233ce667de864))
- **release:** Address roborev #5165 and the site reviews on the privacy policy ([2c6100f](https://github.com/Raylytics/just-my-weather/commit/2c6100fdce1b026ea798ba45386bc2ce831bab36))
- **release:** Privacy policy — positions reach the weather services and device backup, not the developer ([6ee5433](https://github.com/Raylytics/just-my-weather/commit/6ee5433be1847656d56356395a383649d6a03e39))
- **release:** Privacy policy — five wording gaps from the site branch review ([d54beb0](https://github.com/Raylytics/just-my-weather/commit/d54beb04c63af3dab34f2c9fdb552a9daab5c3e9))
- **release:** Privacy policy summary matches the backup disclosure; reflow ([bb802de](https://github.com/Raylytics/just-my-weather/commit/bb802debd54df344bbad1acaf3cdf9004b18de64))
- **release:** Privacy policy summary names the opt-in watch hand-off as a third route ([39959eb](https://github.com/Raylytics/just-my-weather/commit/39959ebe445d9ad65a7e946f3cdddc969ccf14ca))
- **release:** Privacy policy summary — only the weather and place name reach the watch ([2a583a0](https://github.com/Raylytics/just-my-weather/commit/2a583a0e60a31d2f8a94fbd44082d2ca59d21ac6))
- **alerts:** The worker and the screen update the rule list atomically ([e57a978](https://github.com/Raylytics/just-my-weather/commit/e57a9785bf05d10c9f8105865c8a3380a1bcde51))
- **release:** Gen-upload-keystore checks each ignored path separately ([e843205](https://github.com/Raylytics/just-my-weather/commit/e84320519034355d4a6f29ccf71acb271aa9ecf4))
- **support:** Bug report reads real settings, off the main thread ([1768b10](https://github.com/Raylytics/just-my-weather/commit/1768b10135eb3f0e0f8b3be2ffd752e6ef2a89d5))
- **support:** Bug report waits for a settled glance state ([93e837f](https://github.com/Raylytics/just-my-weather/commit/93e837f89e98a2667c04153bea6dbebccd25676e))
- **home:** Failed-fetch messages never carry the place's coordinates ([863dc9b](https://github.com/Raylytics/just-my-weather/commit/863dc9b1df9adbe50cabd39976bbb721d987fab7))
- **metno:** A half-covered day is not a day; a failed point still cuts MET's days ([9356ff7](https://github.com/Raylytics/just-my-weather/commit/9356ff7a5fda06793ad3dd1134883ed520b90147))
- **metno:** The noon test is a half-open interval, so six-hours-off zones keep their days ([43288d3](https://github.com/Raylytics/just-my-weather/commit/43288d32691e0fc63774dea09e979f9474f5e7ab))
- **billing:** A stale device re-asks Play on ITEM_ALREADY_OWNED; honest statuses; validated ad ids ([29a4385](https://github.com/Raylytics/just-my-weather/commit/29a4385193632360387f5cb4aafa8fe136835c8f))
- **billing:** An already-owned refusal reads as checking, then pending or owned ([c50b38a](https://github.com/Raylytics/just-my-weather/commit/c50b38af65ff7054de419dd1a9dba31b326437a5))
- **view:** Feels like is the temperature when no index applies; unreported precip says so ([745a880](https://github.com/Raylytics/just-my-weather/commit/745a8801b7f44087543469c43eacfd847795f2de))
- **support:** The bug report names the glance state, not the R8-renamed class ([d084ae8](https://github.com/Raylytics/just-my-weather/commit/d084ae8aaa74e496a6ba855455cfef409f8c7f4a))
- **theme:** The accent colours every accent role, not just primary ([a124b36](https://github.com/Raylytics/just-my-weather/commit/a124b36092ff171d5885c04b8937486de73b5f49))
- **ads:** The banner reserves its height before the ad loads; CI flows assert what Maestro can see ([6d5f9e5](https://github.com/Raylytics/just-my-weather/commit/6d5f9e5b367588bd71f8eeda675ddc6c5f1b49e3))
- **settings:** About's version line reads 'Version x.x.x (build x)' ([ba37139](https://github.com/Raylytics/just-my-weather/commit/ba371399c74048e2e08822cc2b459f7eb929ffd5))
- **widget:** Read config and data from Glance's per-widget state, seed from live widget ids ([43a219b](https://github.com/Raylytics/just-my-weather/commit/43a219b84e5bad168f460e5e8cbd38feca10c3da))
- **widget:** Review findings — place-gated fallback, offline redraws, Glance child cap, font scale, config overwrite ([b903795](https://github.com/Raylytics/just-my-weather/commit/b903795b77eb05ecf51b609077625120f1485a22))
- **widget:** Carry unneeded forecast data through a tick; scale label reservations; even tile gaps ([37d2b30](https://github.com/Raylytics/just-my-weather/commit/37d2b30afd30e045ccc4f2923a56baa2cf6d6aa8))
- **widget:** Bound the forecast carry to two ticks, on the forecast's own fetch time ([3f4a171](https://github.com/Raylytics/just-my-weather/commit/3f4a1714b083315eaafe3442bda9799f7b1335f6))
- **widget:** Each forecast list carries its own fetch time; the tick's per-list rule is pure ([0598dfe](https://github.com/Raylytics/just-my-weather/commit/0598dfe2660f198c63c480cd3db0249aee8c80f4))
- **places:** The coordinate hint no longer says a point abroad has no forecast ([8ad69ea](https://github.com/Raylytics/just-my-weather/commit/8ad69eab580957b3d213bae43eb3d07713202d99))
- Review findings on the MET-abroad work (roborev 5393, 5394, 5398) ([04fc675](https://github.com/Raylytics/just-my-weather/commit/04fc6750cbdece4c8b6338c96b45a3f9ef1fd770))
- **daily:** Abroad, Daily opens on today, from the rest of today's hours ([5533d90](https://github.com/Raylytics/just-my-weather/commit/5533d9095e0a03a49105d9aafe3455cd0b707126))
- **alerts:** Numbers in rules and notifications can't misstate the threshold ([0d997f2](https://github.com/Raylytics/just-my-weather/commit/0d997f2140fd8da56b45b13f485217681f0f8f42))
- Review findings on regions, the Today tile and alert precision (roborev 5400, 5402, 5408) ([5cd306b](https://github.com/Raylytics/just-my-weather/commit/5cd306b58927364f146ec4aad1ca30e406c87b26))
- **widget:** The picker preview reads 22° outside the US, 72° in it ([7dc123b](https://github.com/Raylytics/just-my-weather/commit/7dc123beafe7faaa4b02688948f51443a1fe9911))
- **regions:** Prepared regions pin their date order and clock ([69109d0](https://github.com/Raylytics/just-my-weather/commit/69109d000e265f50c870b9a96f5065629c850e4a))
- **regions:** South Africa writes the day first (roborev 5409) ([456f3e6](https://github.com/Raylytics/just-my-weather/commit/456f3e622b99543cd26298d53dafb10098057d87))
- **ads:** Don't start the ad SDK where consent is required (roborev 5416) ([9cd03b0](https://github.com/Raylytics/just-my-weather/commit/9cd03b06e62135f08685d8e01ce460d9e78699e4))
- **region:** A place-less refresh can't downgrade the stored clues (roborev 5421) ([67b6f1b](https://github.com/Raylytics/just-my-weather/commit/67b6f1b4305f3340f42e149b6acec0f5279698e4))
- **ads:** Consent fails closed and rests on physical clues only ([f439e48](https://github.com/Raylytics/just-my-weather/commit/f439e4812c92ae165bcc475c76ec9c7efedce106))
- **ads:** Eligibility from this session's physical clues only; the region never confirms itself ([bb35f1f](https://github.com/Raylytics/just-my-weather/commit/bb35f1f109cb3f26d66fd5fda7e4b89afe8829c2))
- **launch:** The location prompt waits for the consent form ([ecc5d55](https://github.com/Raylytics/just-my-weather/commit/ecc5d556713e42a1d6c28b3a2993ef825eaa5002))
- **ads:** Owners skip the consent flow; consent asked once per process (roborev 5436, 5437) ([e038f06](https://github.com/Raylytics/just-my-weather/commit/e038f0650d957ca27f8e86295119a0cb23673d01))
- **ads:** Consent request has three states; a rotation mid-request waits (roborev 5439, 5441) ([b5a952d](https://github.com/Raylytics/just-my-weather/commit/b5a952d7bc0c8fb4643e037060654674aea5d552))
- **ads:** A recreated activity re-asks when the form's activity is gone (roborev 5444) ([99faa0d](https://github.com/Raylytics/just-my-weather/commit/99faa0de1a1ea546723931c00fae5cc0ac4c69e3))
- **ads:** A form torn down with its activity is not a choice ([482bc90](https://github.com/Raylytics/just-my-weather/commit/482bc903071e1e84109b6060efe64d22163ca757))
- **ios:** Roborev findings on the iOS commits (jobs 5832, 5833, 5834) ([785d76e](https://github.com/Raylytics/just-my-weather/commit/785d76edd2d3680c04e4277adc17950d4d8df41a))
- **ios:** Roborev follow-ups (jobs 5842, 5843) ([13bee61](https://github.com/Raylytics/just-my-weather/commit/13bee61d7b82ca094ce9bc68cc06374fabcb3145))
- **home:** The arrange bar replaces the action bar while arranging ([afc8061](https://github.com/Raylytics/just-my-weather/commit/afc8061165f656305d238f3f47806b6e88d6c5a8))
- **arrange:** A full-width tile does not bounce back over the row it crossed ([3d57a56](https://github.com/Raylytics/just-my-weather/commit/3d57a56f1811cb2faa13457bd96d4f73a9def0c3))
- **ui:** Put the keyboard away on iOS — tap outside, after Add, after picking a place (n52) ([d78b15d](https://github.com/Raylytics/just-my-weather/commit/d78b15db974183950da7361a644463487a450470))

### Changed

- One value carries the place's zone and the rows computed in it ([cc466ca](https://github.com/Raylytics/just-my-weather/commit/cc466ca79b705d95cf063e4d97de11145b7e9b9f))
- **customize:** Lift the option pickers into a shared Pickers.kt ([8c9227f](https://github.com/Raylytics/just-my-weather/commit/8c9227fdb131bd6222130a75ce12c160de75c910))
- **shared:** Move the pure logic into shared/androidMain, verbatim ([4d7f763](https://github.com/Raylytics/just-my-weather/commit/4d7f763309c73852e3b5e801cc942d65d9126b9d))
- **shared:** Promote the pure logic to commonMain behind expect seams ([13e44bb](https://github.com/Raylytics/just-my-weather/commit/13e44bb33d2cd342ac7dbcd4119853b94ecb08a8))
- **shared:** The Compose UI and ViewModels run from commonMain ([629215d](https://github.com/Raylytics/just-my-weather/commit/629215d7aafcbaa86858838d0560733fefda6057))
- Platform code stays put behind shared contracts (AlertCheck, AppGraph) ([04beb5c](https://github.com/Raylytics/just-my-weather/commit/04beb5c5d278deafc36bac01e7880d8b9c485277))

[0.4.1]: https://github.com/Raylytics/just-my-weather/compare/v0.1.1...v0.4.1
## [0.1.1] - 2026-07-31

### Fixed

- Inset content for enforced edge-to-edge on Android 15+ ([90639d7](https://github.com/Raylytics/just-my-weather/commit/90639d7ad140c2528eed68bba446de436d46a749))

[0.1.1]: https://github.com/Raylytics/just-my-weather/compare/v0.1.0...v0.1.1
## [0.1.0] - 2026-07-31

### Added

- Scaffold app with NWS data layer and default minimalist view ([e7afee9](https://github.com/Raylytics/just-my-weather/commit/e7afee997a8c79d30baacf5bcaa938dd1c292d34))
- View customization — pick, order, and relabel data points ([f527a22](https://github.com/Raylytics/just-my-weather/commit/f527a2229f628688ef13a6bf8426eaae3d55c6ec))
- Personal alerting — rule-based, quiet by default ([689af47](https://github.com/Raylytics/just-my-weather/commit/689af47b640730b7c67c2bee7c604af934c75ac4))
- Forecast-window alerts (overnight low, frost, conditions ahead) ([d3605e2](https://github.com/Raylytics/just-my-weather/commit/d3605e2eac85345505f882bcdb6e3281a2e19add))
- View density spectrum (spacious ↔ compact) ([b158fb2](https://github.com/Raylytics/just-my-weather/commit/b158fb27f5383df8ee40b2c63e93a707f31b4cb6))
- Theming — light/dark mood, accent color, typeface ([b08fa47](https://github.com/Raylytics/just-my-weather/commit/b08fa47d6edd53967ceb1e21b43d861a732b93f2))
- Precip-chance forecast alerts ('rain within N hours') ([68da086](https://github.com/Raylytics/just-my-weather/commit/68da08629d07117d285471f44729d91b7c6f9356))
- Persist the point cache + cover the forecast endpoint ([c245ddc](https://github.com/Raylytics/just-my-weather/commit/c245ddc9954a4c7b36aa21a7855b893cb118cca3))
- Schedule the alert worker only when rules exist ([76655cf](https://github.com/Raylytics/just-my-weather/commit/76655cfa9b3cbd21cdfbb6a8389a65fa56cf7831))
- Quiet hours — deliver alerts silently overnight ([b599762](https://github.com/Raylytics/just-my-weather/commit/b599762f4ef21a2593bdc597c35be4a84fd49b32))
- Configurable alert polling cadence ([c72b597](https://github.com/Raylytics/just-my-weather/commit/c72b597254c03e9ad939a153c1a9433d4bd4c834))

### Fixed

- Address roborev findings on data layer and smoke flow ([b8e520e](https://github.com/Raylytics/just-my-weather/commit/b8e520ee1472ee6fb960d06126a2138c8cdb7496))
- Address roborev findings on customization and alerting ([a2d7310](https://github.com/Raylytics/just-my-weather/commit/a2d7310d88bb4551c1f79d7ec0f651f04ec2f268))
- Address roborev findings on relabel debounce and toggle check ([1c21a65](https://github.com/Raylytics/just-my-weather/commit/1c21a657b11f83bda45342f10d3e10401e9aa7da))
- Suppress redundant relabel write on dispose ([6b71d42](https://github.com/Raylytics/just-my-weather/commit/6b71d4233788ed86ef203e9b6514f602f9cc16c2))
- Anchor overnight alert window to a single imminent night ([f6b3d38](https://github.com/Raylytics/just-my-weather/commit/f6b3d38ed9fd255b6c1cd2a349250fda0959fc47))
- Roborev findings on density codec and chip-row duplication ([797eaa5](https://github.com/Raylytics/just-my-weather/commit/797eaa555a296892a9599678394b36bfe4173ed8))
- Zero-pad the quiet-hours time range ([ca0e65a](https://github.com/Raylytics/just-my-weather/commit/ca0e65a24d23f18825e14acde1ec14386306c9d8))
- Launcher icon fallback for API 24-25 ([665d637](https://github.com/Raylytics/just-my-weather/commit/665d63728f174bba2b027e8a52220c4d573c7074))

[0.1.0]: https://github.com/Raylytics/just-my-weather/releases/tag/v0.1.0
