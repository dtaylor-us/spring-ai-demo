package org.misoenergy.gridassistant.ai;

import org.misoenergy.gridassistant.domain.model.CongestionAlert;
import org.misoenergy.gridassistant.domain.model.KnowledgeBaseArticle;
import org.misoenergy.gridassistant.domain.model.LmpPrice;
import org.misoenergy.gridassistant.domain.model.LoadForecast;
import org.misoenergy.gridassistant.domain.model.Outage;
import org.misoenergy.gridassistant.service.CongestionService;
import org.misoenergy.gridassistant.service.KnowledgeBaseService;
import org.misoenergy.gridassistant.service.LmpPricingService;
import org.misoenergy.gridassistant.service.LoadForecastService;
import org.misoenergy.gridassistant.service.OutageService;

import java.util.List;

public class GridTools {

    private final LmpPricingService lmpPricingService;
    private final LoadForecastService loadForecastService;
    private final OutageService outageService;
    private final CongestionService congestionService;
    private final KnowledgeBaseService knowledgeBaseService;

    public GridTools(LmpPricingService lmpPricingService,
                     LoadForecastService loadForecastService,
                     OutageService outageService,
                     CongestionService congestionService,
                     KnowledgeBaseService knowledgeBaseService) {
        this.lmpPricingService = lmpPricingService;
        this.loadForecastService = loadForecastService;
        this.outageService = outageService;
        this.congestionService = congestionService;
        this.knowledgeBaseService = knowledgeBaseService;
    }

    public List<LmpPrice> getCurrentPrices(String region) {
        return lmpPricingService.getCurrentPrices(region);
    }

    public List<LoadForecast> getForecasts(String region) {
        return loadForecastService.getForecasts(region);
    }

    public List<Outage> getOutages() {
        return outageService.getOutages();
    }

    public List<CongestionAlert> getCongestionAlerts() {
        return congestionService.getCongestionAlerts();
    }

    public List<KnowledgeBaseArticle> searchKB(String query) {
        return knowledgeBaseService.search(query);
    }

    public String summarizeActions(String question) {
        return "Summary for: " + question +
                " — Monitor outages, check zone pricing, consider redispatch in high congestion zones.";
    }
}
