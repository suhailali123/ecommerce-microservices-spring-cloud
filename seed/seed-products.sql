\set ON_ERROR_STOP on

BEGIN;

DO $$
DECLARE
    existing_products integer;
BEGIN
    SELECT count(*) INTO existing_products FROM product;

    IF EXISTS (SELECT 1 FROM product WHERE name = 'Wireless Mouse M200') THEN
        IF existing_products = 200 THEN
            RAISE NOTICE 'Seed catalog already exists; skipping.';
            RETURN;
        END IF;
        RAISE EXCEPTION 'A partial seed catalog exists; refusing to alter product data.';
    END IF;

    IF existing_products > 0 THEN
        IF existing_products = 4
           AND NOT EXISTS (
               SELECT 1 FROM product
               WHERE name NOT IN (
                   'Keychron K2 Pro',
                   'Logitech MX Master 3S',
                   'Dell UltraSharp U2723QE',
                   'Samsung 990 Pro 1TB'
               )
           )
           AND (SELECT count(DISTINCT name) FROM product) = 4 THEN
            DELETE FROM product
            WHERE name IN (
                'Keychron K2 Pro',
                'Logitech MX Master 3S',
                'Dell UltraSharp U2723QE',
                'Samsung 990 Pro 1TB'
            );
        ELSE
            RAISE EXCEPTION 'Found % existing products outside the known V2 starter data; refusing to overwrite them.', existing_products;
        END IF;
    END IF;

    DELETE FROM category c
    WHERE c.name IN ('Computer & Peripherals', 'Displays', 'Input Devices')
      AND NOT EXISTS (SELECT 1 FROM product p WHERE p.category_id = c.id);
END
$$;

INSERT INTO category (id, name, description)
SELECT nextval('category_seq'), seed.name, seed.description
FROM (VALUES
    ('Electronics', 'Devices, audio, and everyday technology'),
    ('Books', 'Fiction, reference, and learning'),
    ('Home', 'Furniture, kitchen, and home essentials'),
    ('Fashion', 'Clothing, footwear, and accessories'),
    ('Sports', 'Fitness, outdoor, and team sports')
) AS seed(name, description)
WHERE NOT EXISTS (SELECT 1 FROM product WHERE name = 'Wireless Mouse M200')
  AND NOT EXISTS (
      SELECT 1 FROM category existing WHERE existing.name = seed.name
  );

INSERT INTO product (id, available_quantity, description, name, price, category_id)
SELECT
    nextval('product_seq'),
    seed.available_quantity,
    seed.description,
    seed.name,
    seed.price,
    category.id
FROM (VALUES
    ('Wireless Mouse M200', 'Compact 2.4 GHz wireless mouse with adjustable DPI', 24.99, 48, 'Electronics'),
    ('Bluetooth Speaker S10', 'Portable waterproof speaker with rich stereo sound', 59.95, 32, 'Electronics'),
    ('USB-C Hub 7-in-1', 'Aluminum hub with HDMI, USB, and card-reader ports', 39.99, 65, 'Electronics'),
    ('Mechanical Keyboard K87', 'Hot-swappable mechanical keyboard with tactile switches', 89.00, 25, 'Electronics'),
    ('Noise-Cancelling Headphones H5', 'Over-ear wireless headphones with active noise cancellation', 179.99, 18, 'Electronics'),
    ('Webcam Full HD C20', '1080p webcam with dual microphones and privacy cover', 54.50, 41, 'Electronics'),
    ('Portable SSD 1TB P1', 'Rugged USB-C solid-state drive with 1 TB storage', 119.00, 27, 'Electronics'),
    ('Smart LED Bulb A19', 'Dimmable Wi-Fi bulb with warm-to-cool white light', 14.99, 90, 'Electronics'),
    ('Wireless Charger 15W', 'Fast Qi charging pad with non-slip surface', 22.95, 74, 'Electronics'),
    ('4K Monitor 27-inch D27', '27-inch IPS display with 4K resolution and USB-C', 429.00, 12, 'Electronics'),
    ('Router Wi-Fi 6 AX1800', 'Dual-band router with gigabit ports and parental controls', 99.99, 20, 'Electronics'),
    ('Power Bank 20000mAh', 'High-capacity USB-C battery with fast charging', 44.95, 36, 'Electronics'),
    ('USB Microphone M30', 'Cardioid condenser microphone for calls and recording', 69.00, 29, 'Electronics'),
    ('Action Camera X4', 'Water-resistant action camera with stabilized 4K video', 249.99, 14, 'Electronics'),
    ('E-Reader 6-inch E6', 'Glare-free e-reader with adjustable front light', 129.00, 22, 'Electronics'),
    ('Smartwatch Active W2', 'Fitness smartwatch with GPS and heart-rate tracking', 199.00, 17, 'Electronics'),
    ('Bluetooth Earbuds T12', 'True wireless earbuds with charging case and touch controls', 49.99, 43, 'Electronics'),
    ('Laptop Stand Aluminum L1', 'Adjustable ventilated stand for laptops up to 16 inches', 35.00, 56, 'Electronics'),
    ('HDMI Cable 2m Ultra', 'Braided 4K-compatible HDMI cable, two meters long', 11.99, 100, 'Electronics'),
    ('Surge Protector 8-Outlet', 'Eight-outlet power strip with overload protection', 28.50, 62, 'Electronics'),
    ('Graphics Tablet S6', 'Pressure-sensitive drawing tablet with compact stylus', 79.99, 19, 'Electronics'),
    ('Digital Camera Compact Z1', 'Compact 20 MP camera with optical image stabilization', 319.00, 11, 'Electronics'),
    ('Smart Plug Mini P2', 'App-controlled smart plug with scheduling support', 12.50, 88, 'Electronics'),
    ('Desk Lamp LED L3', 'Adjustable LED desk lamp with touch dimmer and USB port', 32.99, 39, 'Electronics'),
    ('Memory Card 128GB U3', 'High-speed 128 GB microSD card for cameras and phones', 18.99, 70, 'Electronics'),
    ('Gaming Controller G8', 'Wireless game controller with vibration feedback', 64.95, 26, 'Electronics'),
    ('Mini Projector P4', 'Portable 1080p projector with HDMI and built-in speaker', 289.00, 10, 'Electronics'),
    ('Car Phone Mount C1', 'Adjustable dashboard mount with magnetic phone holder', 16.95, 58, 'Electronics'),
    ('Ethernet Switch 8-Port', 'Gigabit unmanaged switch for home networks', 31.99, 34, 'Electronics'),
    ('USB-C Cable 2m C2', 'Durable 100 W USB-C charging and data cable', 9.99, 95, 'Electronics'),
    ('Soundbar Compact B3', 'Compact TV soundbar with Bluetooth and optical input', 149.00, 15, 'Electronics'),
    ('Smart Doorbell D2', 'Wi-Fi video doorbell with motion alerts and night vision', 109.00, 13, 'Electronics'),
    ('Digital Photo Frame F8', '10-inch Wi-Fi photo frame with a crisp IPS display', 89.99, 21, 'Electronics'),
    ('Portable Radio R5', 'Rechargeable AM/FM radio with emergency flashlight', 34.99, 24, 'Electronics'),
    ('Action Camera Mount Kit A2', 'Multi-piece mounting kit for compatible action cameras', 19.50, 47, 'Electronics'),
    ('Smart Scale S3', 'Bluetooth body-weight scale with a clear digital display', 27.99, 31, 'Electronics'),
    ('Wireless Presenter R2', 'USB presentation remote with laser pointer', 25.00, 28, 'Electronics'),
    ('Battery Charger AA C4', 'Four-slot smart charger with four rechargeable cells', 23.99, 40, 'Electronics'),
    ('Noise Meter Pocket N1', 'Handheld digital sound-level meter for home use', 39.00, 16, 'Electronics'),
    ('USB-C Docking Station D9', 'Dual-display docking station with Ethernet and 90 W power', 199.99, 10, 'Electronics'),
    ('The Quiet Harbor', 'Contemporary novel about family and a coastal town', 18.99, 44, 'Books'),
    ('A Map of Small Wonders', 'Illustrated collection of short stories and reflections', 16.50, 38, 'Books'),
    ('The Last Orchard', 'Literary mystery set in a rural apple-growing community', 21.00, 33, 'Books'),
    ('Beginner Baking at Home', 'Step-by-step guide to breads, cakes, and pastries', 24.95, 29, 'Books'),
    ('Everyday Italian Kitchen', 'Approachable Italian recipes for weeknight cooking', 29.99, 25, 'Books'),
    ('The Practical Garden Guide', 'Seasonal advice for growing vegetables in small spaces', 22.50, 31, 'Books'),
    ('Learn Python Projects', 'Hands-on programming exercises for new developers', 34.00, 20, 'Books'),
    ('Modern Web Design Basics', 'A practical introduction to accessible web interfaces', 32.99, 18, 'Books'),
    ('World Atlas for Curious Minds', 'Color maps and geography facts for young readers', 27.50, 26, 'Books'),
    ('The Mountain Between Us', 'Adventure novel about a trek across the high country', 17.99, 41, 'Books'),
    ('History of the Silk Road', 'Accessible history of trade and travel across Asia', 28.00, 16, 'Books'),
    ('Small Space Living', 'Ideas for organizing and furnishing compact homes', 23.95, 27, 'Books'),
    ('Mindful Mornings Journal', 'Guided journal with prompts for daily reflection', 14.99, 52, 'Books'),
    ('The Complete Astronomy Handbook', 'Stargazing guide with seasonal sky charts', 31.50, 14, 'Books'),
    ('Great Lakes Wildlife', 'Field guide to animals and habitats around the lakes', 26.00, 19, 'Books'),
    ('The Art of Clear Writing', 'Practical techniques for stronger everyday writing', 20.99, 34, 'Books'),
    ('Classic Detective Stories', 'A curated collection of classic short mysteries', 15.95, 46, 'Books'),
    ('Healthy Meals in 30 Minutes', 'Quick balanced recipes with simple ingredients', 25.00, 32, 'Books'),
    ('A Beginner''s Guide to Drawing', 'Friendly lessons in line, shape, shading, and color', 19.50, 37, 'Books'),
    ('The River and the Road', 'Family saga following generations in a river valley', 18.00, 23, 'Books'),
    ('Personal Finance Made Simple', 'Clear fundamentals for budgeting and saving', 21.95, 28, 'Books'),
    ('Nature Sketchbook', 'Blank and guided pages for outdoor observations', 12.99, 60, 'Books'),
    ('The Northern Lights', 'A photographic journey through Arctic landscapes', 39.00, 12, 'Books'),
    ('Home Coffee Brewing', 'Methods and recipes for better coffee at home', 24.00, 21, 'Books'),
    ('Understanding Local Birds', 'Illustrated identification guide to common birds', 18.50, 30, 'Books'),
    ('The History of Modern Music', 'Stories behind influential artists and recordings', 33.00, 15, 'Books'),
    ('Woodworking for Beginners', 'Safe foundational projects for a home workshop', 29.50, 17, 'Books'),
    ('The City Garden Cookbook', 'Fresh seasonal meals inspired by urban gardens', 27.00, 24, 'Books'),
    ('World Folktales Collection', 'Traditional tales retold from around the world', 16.99, 39, 'Books'),
    ('A Guide to Better Sleep', 'Evidence-informed habits for a healthier bedtime', 19.99, 35, 'Books'),
    ('The Lighthouse Keeper', 'Historical fiction about a remote island community', 20.00, 22, 'Books'),
    ('Essential Home Repairs', 'Illustrated reference for common household fixes', 30.00, 18, 'Books'),
    ('Ocean Life for Kids', 'Colorful introduction to marine animals and habitats', 14.50, 48, 'Books'),
    ('The Weekend Hiker', 'Trail planning, navigation, and safety for day trips', 23.00, 26, 'Books'),
    ('Poems for Every Season', 'A thoughtfully selected collection of seasonal poetry', 17.50, 31, 'Books'),
    ('The Design of Everyday Things', 'Thoughtful guide to clear and usable product design', 36.00, 13, 'Books'),
    ('Cooking with Whole Grains', 'Everyday recipes featuring nutritious whole grains', 26.50, 20, 'Books'),
    ('A Short History of Photography', 'An illustrated introduction to photographic history', 28.99, 11, 'Books'),
    ('The Little Book of Puzzles', 'Portable collection of logic games and brain teasers', 9.99, 67, 'Books'),
    ('Mindful Parenting Notes', 'Practical reflections for calmer family routines', 22.00, 19, 'Books'),
    ('Oakwood Side Table', 'Solid-finish side table with a lower storage shelf', 89.00, 18, 'Home'),
    ('Cotton Duvet Cover Queen', 'Breathable cotton duvet cover with button closure', 74.99, 24, 'Home'),
    ('Ceramic Dinner Set 16-Piece', 'Stoneware dinner set for four with a glazed finish', 68.50, 21, 'Home'),
    ('Stainless Steel Saucepan 2L', 'Everyday saucepan with tempered glass lid', 34.99, 35, 'Home'),
    ('Bamboo Cutting Board Large', 'Reversible bamboo board with juice groove', 22.00, 42, 'Home'),
    ('Linen Cushion Cover Pair', 'Textured linen-look cushion covers in a neutral shade', 19.99, 49, 'Home'),
    ('Woven Laundry Basket 40L', 'Lidded laundry hamper with sturdy carry handles', 39.50, 27, 'Home'),
    ('LED Floor Lamp Arc', 'Slim floor lamp with adjustable reading light', 99.00, 13, 'Home'),
    ('Glass Storage Jar Set', 'Four clear kitchen jars with airtight bamboo lids', 28.00, 33, 'Home'),
    ('Microfiber Bath Towel Set', 'Soft quick-drying bath towels in a three-piece set', 32.99, 38, 'Home'),
    ('Wall Clock Silent 30cm', 'Minimal wall clock with quiet sweep movement', 24.50, 29, 'Home'),
    ('Nonstick Frying Pan 28cm', 'Durable nonstick skillet with heat-resistant handle', 37.99, 30, 'Home'),
    ('Entryway Shoe Rack 3-Tier', 'Compact metal shoe rack with three storage levels', 42.00, 16, 'Home'),
    ('Fleece Throw Blanket', 'Lightweight brushed fleece throw for sofa or travel', 26.95, 45, 'Home'),
    ('Porcelain Table Vase', 'Hand-finished decorative vase with a matte surface', 21.50, 19, 'Home'),
    ('Vacuum Storage Bags 6-Pack', 'Reusable space-saving bags with a hand pump', 18.00, 57, 'Home'),
    ('Memory Foam Pillow Standard', 'Supportive ventilated memory-foam bed pillow', 49.99, 23, 'Home'),
    ('Reusable Food Container Set', 'Five nesting food containers with secure lids', 25.00, 40, 'Home'),
    ('Bistro Dining Chair', 'Wood-frame dining chair with a woven seat', 119.00, 12, 'Home'),
    ('Curtain Panel Blackout 2-Pack', 'Room-darkening curtain panels with metal eyelets', 54.00, 22, 'Home'),
    ('Cast Iron Dutch Oven 5qt', 'Enamel-coated cast iron pot for slow cooking', 89.99, 14, 'Home'),
    ('Framed Botanical Print', 'Archival-style botanical art print in a wood frame', 46.00, 15, 'Home'),
    ('Stainless Travel Mug 450ml', 'Insulated leak-resistant mug for hot and cold drinks', 24.99, 63, 'Home'),
    ('Indoor Herb Planter Trio', 'Three ceramic planters with matching drip trays', 29.00, 26, 'Home'),
    ('Cotton Bath Mat', 'Absorbent textured cotton mat with a nonslip backing', 23.50, 34, 'Home'),
    ('Adjustable Closet Organizer', 'Expandable hanging organizer with fabric shelves', 31.00, 28, 'Home'),
    ('Bedside Alarm Clock Wood', 'Compact digital alarm clock with dimmable display', 33.99, 17, 'Home'),
    ('Electric Kettle 1.7L', 'Rapid-boil kettle with auto shut-off and water gauge', 44.00, 20, 'Home'),
    ('Silicone Baking Mat Pair', 'Reusable oven-safe baking mats for sheet pans', 15.99, 54, 'Home'),
    ('Modular Bookcase 5-Shelf', 'Five-shelf bookcase with a clean modern profile', 149.00, 10, 'Home'),
    ('Waffle Weave Hand Towels', 'Set of two absorbent cotton hand towels', 16.50, 47, 'Home'),
    ('Under-Sink Storage Shelf', 'Adjustable two-level organizer for cleaning supplies', 27.99, 25, 'Home'),
    ('Pendant Light Glass Shade', 'Clear glass pendant shade with warm metal fittings', 79.00, 11, 'Home'),
    ('Quilted Mattress Protector Queen', 'Water-resistant mattress cover with fitted skirt', 41.99, 18, 'Home'),
    ('Wooden Serving Tray', 'Acacia serving tray with cutout carry handles', 28.50, 32, 'Home'),
    ('Bathroom Soap Dispenser Set', 'Coordinated ceramic dispenser and tumbler set', 25.99, 20, 'Home'),
    ('Foldable Step Stool', 'Lightweight folding stool with a nonslip standing surface', 30.00, 22, 'Home'),
    ('Wool Blend Area Rug 5x7', 'Soft low-pile rug in a versatile geometric pattern', 189.00, 10, 'Home'),
    ('Digital Kitchen Scale', 'Compact kitchen scale with clear LCD readout', 19.00, 37, 'Home'),
    ('Fragrance-Free Candle Set', 'Three clean-burning soy candles in glass jars', 27.50, 31, 'Home'),
    ('Classic Cotton T-Shirt M', 'Midweight crew-neck cotton T-shirt in a relaxed fit', 19.99, 52, 'Fashion'),
    ('Everyday Denim Jeans 32', 'Straight-leg stretch denim with five-pocket styling', 59.00, 24, 'Fashion'),
    ('Lightweight Rain Jacket L', 'Packable water-resistant jacket with adjustable hood', 78.50, 17, 'Fashion'),
    ('Canvas Weekend Tote', 'Durable cotton-canvas tote with interior pocket', 29.99, 35, 'Fashion'),
    ('Leather Belt Classic 34', 'Full-grain leather belt with brushed metal buckle', 44.00, 20, 'Fashion'),
    ('Wool Blend Beanie', 'Rib-knit beanie made with a soft wool blend', 24.50, 33, 'Fashion'),
    ('Running Shoes Pace 2', 'Breathable road-running shoes with cushioned midsole', 109.99, 15, 'Fashion'),
    ('Linen Button-Down Shirt M', 'Relaxed linen-blend shirt with a button front', 64.00, 18, 'Fashion'),
    ('Everyday Crossbody Bag', 'Compact crossbody bag with adjustable shoulder strap', 49.99, 22, 'Fashion'),
    ('Cotton Crew Socks 5-Pack', 'Comfortable cotton-blend socks with reinforced heels', 17.00, 60, 'Fashion'),
    ('Fleece Zip Hoodie L', 'Soft fleece hoodie with full zip and front pockets', 55.00, 19, 'Fashion'),
    ('Polarized Sunglasses S4', 'Lightweight sunglasses with polarized UV-protection lenses', 39.95, 27, 'Fashion'),
    ('Pleated Midi Skirt M', 'Flowing mid-length skirt with a comfortable waistband', 48.00, 16, 'Fashion'),
    ('Leather Card Wallet', 'Slim leather wallet with six card slots', 32.99, 24, 'Fashion'),
    ('Canvas High-Top Sneakers', 'Classic canvas sneakers with cushioned footbed', 52.00, 21, 'Fashion'),
    ('Puffer Vest Medium', 'Light insulated vest with zip pockets and stand collar', 84.50, 13, 'Fashion'),
    ('Silk-Feel Scarf Floral', 'Lightweight patterned scarf with softly finished edges', 28.00, 30, 'Fashion'),
    ('Chino Shorts 34', 'Cotton-stretch shorts with a clean tailored fit', 42.00, 25, 'Fashion'),
    ('Leather Ankle Boots 9', 'Everyday ankle boots with a low stacked heel', 139.00, 11, 'Fashion'),
    ('Sports Bra Medium Support M', 'Moisture-wicking medium-support training bra', 36.99, 28, 'Fashion'),
    ('Classic Baseball Cap', 'Adjustable cotton cap with a curved brim', 21.00, 41, 'Fashion'),
    ('Merino Blend Hiking Socks', 'Cushioned merino-blend socks for long walks', 22.50, 37, 'Fashion'),
    ('Wrap Dress Navy M', 'Knee-length wrap dress with a tie waist', 72.00, 14, 'Fashion'),
    ('Waterproof Daypack 18L', 'Lightweight daypack with a rain-resistant outer shell', 69.99, 20, 'Fashion'),
    ('Gold Tone Hoop Earrings', 'Lightweight polished hoops with secure clasps', 26.00, 39, 'Fashion'),
    ('Thermal Base Layer Top L', 'Warm moisture-managing base layer for cool weather', 45.00, 18, 'Fashion'),
    ('Relaxed Fit Joggers M', 'Soft cotton-blend joggers with drawstring waist', 39.99, 26, 'Fashion'),
    ('Woven Straw Sun Hat', 'Wide-brim summer hat with a comfortable inner band', 34.50, 22, 'Fashion'),
    ('Leather Laptop Sleeve 14-inch', 'Padded sleeve with soft lining for a 14-inch laptop', 58.00, 12, 'Fashion'),
    ('Knit Cardigan Button Front L', 'Textured knit cardigan with a classic button front', 68.00, 15, 'Fashion'),
    ('Minimalist Watch W5', 'Analog wristwatch with stainless case and leather strap', 129.00, 10, 'Fashion'),
    ('Foldable Umbrella Compact', 'Wind-resistant folding umbrella with automatic open', 27.00, 32, 'Fashion'),
    ('Swim Shorts Quick-Dry M', 'Light quick-dry swim shorts with mesh lining', 33.00, 24, 'Fashion'),
    ('Cotton Pajama Set L', 'Soft long-sleeve pajama set in breathable cotton', 57.50, 16, 'Fashion'),
    ('Classic Leather Loafers 10', 'Slip-on leather loafers with flexible rubber sole', 119.00, 11, 'Fashion'),
    ('Travel Organizer Pouch Set', 'Three zip pouches for organizing travel essentials', 23.99, 44, 'Fashion'),
    ('Yoga Mat Comfort 6mm', 'Non-slip 6 mm exercise mat with carry strap', 34.99, 38, 'Sports'),
    ('Adjustable Dumbbell 10kg', 'Compact adjustable dumbbell with secure weight plates', 79.00, 15, 'Sports'),
    ('Stainless Water Bottle 750ml', 'Double-wall insulated bottle with leakproof lid', 27.50, 43, 'Sports'),
    ('Resistance Bands 5-Pack', 'Five resistance levels with a storage carry bag', 19.99, 56, 'Sports'),
    ('Basketball Indoor Outdoor Size 7', 'Durable composite basketball with deep-grip channels', 32.00, 22, 'Sports'),
    ('Soccer Ball Training Size 5', 'Machine-stitched training ball for outdoor play', 29.95, 25, 'Sports'),
    ('Tennis Racket Control 100', 'Balanced graphite racket for recreational players', 89.00, 12, 'Sports'),
    ('Badminton Set Portable', 'Two rackets, shuttlecocks, and a compact net', 54.00, 18, 'Sports'),
    ('Cycling Helmet Road M', 'Ventilated road helmet with adjustable fit system', 69.99, 17, 'Sports'),
    ('Foam Roller Recovery 45cm', 'Textured foam roller for warm-up and muscle recovery', 24.00, 37, 'Sports'),
    ('Jump Rope Speed Adjustable', 'Lightweight speed rope with adjustable cable length', 14.50, 60, 'Sports'),
    ('Hiking Poles Pair Aluminum', 'Adjustable trekking poles with ergonomic grips', 48.00, 21, 'Sports'),
    ('Camping Lantern Rechargeable', 'Bright rechargeable lantern with multiple light modes', 36.99, 26, 'Sports'),
    ('Sleeping Bag Three-Season', 'Compact three-season sleeping bag for camping trips', 99.00, 13, 'Sports'),
    ('Trekking Backpack 35L', 'Comfortable hiking pack with rain cover and hip belt', 129.00, 10, 'Sports'),
    ('Fishing Tackle Starter Kit', 'Organized starter tackle box with essential lures', 39.00, 19, 'Sports'),
    ('Swim Goggles Anti-Fog', 'Comfort-fit swim goggles with anti-fog lenses', 18.99, 42, 'Sports'),
    ('Kickboard Training Foam', 'Lightweight swim kickboard for technique practice', 16.00, 31, 'Sports'),
    ('Table Tennis Paddle Set', 'Two paddles and three balls in a storage case', 25.99, 28, 'Sports'),
    ('Pickleball Paddle Graphite', 'Lightweight graphite paddle with cushioned grip', 64.00, 14, 'Sports'),
    ('Hockey Training Stick 60-inch', 'Composite training stick with durable blade', 79.99, 12, 'Sports'),
    ('Baseball Glove 12-inch', 'Soft leather-look glove for recreational baseball', 45.00, 16, 'Sports'),
    ('Softball Bat Aluminum 32-inch', 'Lightweight aluminum bat for casual softball games', 69.00, 11, 'Sports'),
    ('Volleyball Official Size', 'Soft-touch volleyball for indoor and outdoor play', 28.00, 23, 'Sports'),
    ('Football Training Ball Size 5', 'All-weather football with textured grip surface', 24.99, 20, 'Sports'),
    ('Kettlebell Cast Iron 8kg', 'Single-piece cast-iron kettlebell with smooth handle', 42.00, 18, 'Sports'),
    ('Push-Up Bars Pair', 'Stable push-up handles with nonslip padded grips', 21.50, 34, 'Sports'),
    ('Exercise Ball 65cm', 'Anti-burst stability ball with inflation pump', 26.00, 27, 'Sports'),
    ('Running Belt Reflective', 'Low-profile running belt with reflective details', 19.00, 40, 'Sports'),
    ('Trail Running Hydration Vest', 'Lightweight hydration vest with two soft-flask pockets', 89.99, 12, 'Sports'),
    ('Sports Duffel Bag 40L', 'Roomy training duffel with ventilated shoe compartment', 49.00, 22, 'Sports'),
    ('Camping Cookware Nesting Set', 'Compact aluminum pot and pan set for campsite cooking', 37.50, 16, 'Sports'),
    ('Portable Camp Chair', 'Folding outdoor chair with carry bag and cup holder', 44.00, 19, 'Sports'),
    ('Climbing Chalk Bag', 'Drawstring chalk bag with adjustable waist belt', 23.00, 15, 'Sports'),
    ('Disc Golf Driver Set', 'Three beginner discs with a reusable carry pouch', 31.00, 24, 'Sports'),
    ('Badminton Shuttlecocks 6-Pack', 'Durable nylon shuttlecocks for practice and recreation', 12.99, 50, 'Sports'),
    ('Balance Board Trainer', 'Wooden balance board for stability and coordination', 58.00, 10, 'Sports'),
    ('Golf Putting Mat 2m', 'Indoor putting mat with alignment markings and cup', 47.99, 13, 'Sports'),
    ('Boxing Hand Wraps Pair', 'Breathable cotton hand wraps with thumb loops', 11.50, 46, 'Sports'),
    ('Fitness Timer Interval', 'Compact interval timer with audible workout alerts', 29.00, 18, 'Sports'),
    ('Merino Wool Coat L', 'Warm tailored coat made from a soft merino blend', 229.00, 12, 'Fashion'),
    ('Leather Chelsea Boots 8', 'Pull-on leather boots with elastic side panels', 149.00, 10, 'Fashion'),
    ('Running Leggings High-Rise M', 'Stretch training leggings with a secure high-rise waist', 54.00, 20, 'Fashion'),
    ('Canvas Belt Bag', 'Hands-free canvas belt bag with an adjustable strap', 29.00, 10, 'Fashion')
) AS seed(name, description, price, available_quantity, category_name)
CROSS JOIN LATERAL (
    SELECT c.id
    FROM category c
    WHERE c.name = seed.category_name
    ORDER BY c.id
    LIMIT 1
) AS category
WHERE NOT EXISTS (SELECT 1 FROM product WHERE name = 'Wireless Mouse M200');

COMMIT;
