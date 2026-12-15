-- A label serving in ml was also written as the food's default portion with gram_weight = the ml (FDC Branded
-- import and label products of the bot): 60 ml of maple syrup became a "1 serving (4 Tbsp)" portion of 60 g. A
-- portion is a weight, and the weight of a volume is unknown. The importer and the label form no longer write
-- them (S3-01, issue #32); this removes the ones written before. The label serving itself stays in
-- branded_serving, so "1 serving" buttons and the app's serving unit are unchanged.
DELETE FROM nutri_bot.food_portion p
USING nutri_bot.branded_serving b
WHERE p.food_id = b.food_id
  AND b.serving_unit = 'ml'
  AND p.source_portion_id IS NULL
  AND p.seq = 0
  AND p.gram_weight = b.serving_size
  AND (p.description = '1 serving' OR p.description LIKE '1 serving (%');
