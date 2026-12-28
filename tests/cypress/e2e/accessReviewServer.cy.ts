import {createSite, createUser, deleteSite, deleteUser, grantRoles} from '@jahia/cypress';
import {checkAccessibility, openServerPage, openTab, PANEL, randomPassword, readDataAgain, readDownload, row} from '../support/page';

const SITE = 'accessReviewServerSite';
const EDITOR = 'accessreviewservereditor';
const PREFIX = 'accessreviewfiller';
const ON_A_PAGE = '/users/accessreviewonapage';
const PAGE_SIZE = 50;
const FILLERS = {NUMBER: String(PAGE_SIZE + 1), PREFIX};

const cleanUp = () => {
    cy.executeGroovy('deleteAccounts.groovy', FILLERS);
    deleteUser(EDITOR);
    deleteSite(SITE);
};

describe('Access review of the server, in the administration', () => {
    before(() => {
        // An earlier run that was stopped can leave its data
        cleanUp();
        // The module is not enabled on this site: the page of the server does not need it
        createSite(SITE, {templateSet: 'dx-base-demo-templates', serverName: 'access-review-server.local', locale: 'en'});
        createUser(EDITOR, randomPassword());
        grantRoles(`/sites/${SITE}`, ['editor'], EDITOR, 'USER');
        grantRoles('/sites/systemsite', ['reviewer'], EDITOR, 'USER');
        cy.executeGroovy('createAccounts.groovy', FILLERS);
        cy.executeGroovy('createRecordOnPage.groovy', {SITEKEY: SITE, USERPATH: ON_A_PAGE});
        readDataAgain();
    });

    after(() => {
        cy.logout();
        cleanUp();
    });

    beforeEach(() => {
        // One session for all tests: a license can limit the number of logged-in users
        cy.loginAndStoreSession();
        openServerPage();
    });

    it('is in the menu of the administration', () => {
        cy.contains('h2', 'Access review of the server').should('be.visible');
        cy.contains('[role="treeitem"], .moonstone-treeView_item', 'Access review').should('be.visible');
    });

    it('shows the roles of a user on all sites', () => {
        cy.get(PANEL).find('input').type(EDITOR);
        cy.contains('button', 'Find').click();
        cy.contains(`${PANEL} li button`, EDITOR).click();

        row('editor').should('contain', `/sites/${SITE}`);
        row('reviewer').should('contain', '/sites/systemsite');
        checkAccessibility();
    });

    it('shows the full administrators', () => {
        openTab('By role');

        cy.contains('caption', 'Full administrator').should('be.visible');
        row('/users/root').should('contain', '/groups/administrators');
        checkAccessibility();
    });

    it('shows all accounts page by page and exports all lines', () => {
        openTab('Unused accounts');
        cy.contains(PANEL, 'Logins are recorded since').should('be.visible');
        cy.get(PANEL).find('input[type="checkbox"]').uncheck();
        cy.contains('button', 'Apply').click();
        cy.contains('[role="status"]', `Lines 1 to ${PAGE_SIZE} of`).should('be.visible');
        cy.get(`${PANEL} tbody tr`).should('have.length', PAGE_SIZE);
        checkAccessibility();
        cy.get(`${PANEL} tbody tr th`).first().invoke('text').then(first => {
            cy.contains('button', 'Next page').click();
            cy.contains('[role="status"]', `Lines ${PAGE_SIZE + 1} to`).should('be.visible');
            cy.contains(`${PANEL} tbody th`, new RegExp(`^${first}$`)).should('not.exist');
            cy.contains('button', 'Previous page').click();
            cy.contains('[role="status"]', `Lines 1 to ${PAGE_SIZE} of`).should('be.visible');
            cy.get(`${PANEL} tbody tr th`).first().should('have.text', first);
        });
        cy.contains('button', 'Previous page').should('have.attr', 'aria-disabled', 'true');
        cy.contains('button', 'Export').click();

        readDownload('accounts').then((csv: string) => {
            const fillers = csv.split('\n').filter(line => line.includes(PREFIX));
            expect(fillers).to.have.length(PAGE_SIZE + 1);
            // The logins are those of the history
            expect(csv).not.to.contain(ON_A_PAGE);
        });
    });
});
