package org.pih.warehouse

import grails.testing.gorm.DataTest
import grails.testing.web.controllers.ControllerUnitTest
import spock.lang.Specification

import org.pih.warehouse.core.Location
import org.pih.warehouse.inventory.ProductAvailabilityService
import org.pih.warehouse.product.Product
import org.pih.warehouse.product.ProductService

class JsonControllerSearchSpec extends Specification implements DataTest, ControllerUnitTest<JsonController> {

    Product p1
    Product p2
    Product p3
    Location location

    void setupSpec() {
        mockDomains(Product, Location)
    }

    void setup() {
        GroovyMock(LocalizationUtil, global: true)
        LocalizationUtil.currentLocale >> Locale.ENGLISH

        p1 = new Product(productCode: 'BP1', name: 'Bench One', synonyms: []).save(validate: false)
        p2 = new Product(productCode: 'BP2', name: 'Bench Two', synonyms: []).save(validate: false)
        p3 = new Product(productCode: 'BP3', name: 'Bench Three', synonyms: []).save(validate: false)
        location = new Location().save(validate: false)
        session.warehouse = [id: location.id]
        config.openboxes.typeahead.minLength = 3

        ProductService productService = Stub(ProductService)
        // searchProducts joins synonyms/suppliers, so the same product comes back more than once
        productService.searchProducts(_, _) >> [p1, p2, p1, p3, p2, p1]
        controller.productService = productService

        ProductAvailabilityService productAvailabilityService = Stub(ProductAvailabilityService)
        productAvailabilityService.getQuantityAvailableToPromiseByProduct(_, _) >> [(p2.id): 7]
        controller.productAvailabilityService = productAvailabilityService
    }

    void 'globalSearch returns each product once, in reversed first-occurrence order'() {
        given:
        params.term = 'Bench'

        when:
        controller.globalSearch()

        then:
        response.json*.id == [p3.id, p2.id, p1.id]
        response.json*.label == ['BP3 Bench Three  [0 EA]', 'BP2 Bench Two  [7 EA]', 'BP1 Bench One  [0 EA]']
    }

    void 'globalSearch skips the search when a term is shorter than minLength'() {
        given:
        params.term = 'Bench BP'

        when:
        controller.globalSearch()

        then:
        response.text == '[]'
    }

    void 'globalSearch and findProductByName keep two products that share a name, in the base order'() {
        given:
        Product twinA = new Product(productCode: 'BP4', name: 'Bench Twin', synonyms: []).save(validate: false)
        Product twinB = new Product(productCode: 'BP5', name: 'Bench Twin', synonyms: []).save(validate: false)
        ProductService productService = Stub(ProductService)
        productService.searchProducts(_, _) >> [twinA, twinB, twinA, twinB, twinA]
        controller.productService = productService
        // findProductByName reads tag libraries (never label, handling icons) that unit tests don't wire
        [twinA, twinB].each { it.metaClass.getHandlingIcons = { -> [] } }
        controller.metaClass.getWarehouse = { -> [message: { Map attrs -> 'Never' }] }
        params.term = 'Twin'

        when:
        controller.globalSearch()

        then:
        response.json*.id == [twinB.id, twinA.id]

        when:
        response.reset()
        params.skipQuantity = 'true'
        controller.findProductByName()

        then:
        response.json*.id == [twinB.id, twinA.id]
    }
}
