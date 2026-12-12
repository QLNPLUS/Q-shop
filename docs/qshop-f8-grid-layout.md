# F8: trade grid position

QShop's client-side F8 editor selects the trade grid immediately when opened on the shop screen. Drag the outlined grid or move it with the arrow keys (5 px, or 1 px with Alt). Press Delete or Backspace when the grid is selected to reset only the current position. F8 does not change trades, shop contents or anyone else's layout.

The current tab and search determine the number of occupied rows. A 32-slot page (8 columns × 4 rows) fits without scrolling; a wide card occupies two adjacent slots and can wrap. An overflowing grid keeps its traditional scrollbar geometry. A grid that fits shares the same card widths, column spacing and row pitch, but the whole grid is horizontally centered without reserving scrollbar space. The last row is not centered separately.

Client overrides in config/qshop_layout.json are independent for each existing screen layout. Existing layouts.*.widgets.grid is still in use as the scrollbar anchor; layouts.*.widgets.grid_no_scroll sets the fit-to-one-page anchor. An absent override uses the corresponding resource-pack setting (if any), otherwise the built-in default. Reset removes only the active entry. The old unscoped widgets map retains its original standard-layout behavior.
